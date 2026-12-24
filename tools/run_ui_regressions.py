#!/usr/bin/env python3
"""Run browser-level Field UI regressions through tools/field_backdoor.py.

The tests here cover command-palette and controller-page behavior that is too
frontend-specific for the snippet-oriented FIELD_TEST runner. Each test returns
structured assertion data through page-eval and captures a representative
screenshot. Passing screenshots are retained as a rolling history; the newest
failure screenshot is kept separately for quick inspection.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import time
import urllib.request
from dataclasses import dataclass
from pathlib import Path
from typing import Any

try:
    from .field_python_env import ensure_repo_python
except ImportError:  # Executed as tools/run_ui_regressions.py rather than imported as a package.
    from field_python_env import ensure_repo_python

if __name__ == "__main__":
    # PIL is imported below; websockets is what the backdoor children it spawns with
    # sys.executable need. Only the entrypoint re-execs -- importing this module never does.
    ensure_repo_python(("PIL", "websockets"))

from PIL import Image  # noqa: E402

from verification_runtime import automation_port_is_available, run_with_watchdog, verification_lock  # noqa: E402


TOOLS_ROOT = Path(__file__).resolve().parent
REPO_ROOT = TOOLS_ROOT.parent
BACKDOOR_PATH = TOOLS_ROOT / "field_backdoor.py"
BUILD_ROOT = REPO_ROOT / "build" / "ui-regressions"
GENERATED_ROOT = BUILD_ROOT / "generated"
ARTIFACT_ROOT = BUILD_ROOT / "artifacts"
RESULTS_PATH = BUILD_ROOT / "results.json"

DEFAULT_TIMEOUT = 30.0
PLAYWRIGHT_TIMEOUT = 180.0
PASS_SCREENSHOT_LIMIT = 5


class UiRegressionError(RuntimeError):
    pass


@dataclass(frozen=True)
class UiRegression:
    id: str
    description: str
    commands: list[str]
    screenshot: str
    document: str | None = None


STACK_MARKER_SNIPPET = """\
println(1)
"""

EDITABLE_LINES_SNIPPET = """\
val foo = fline {
    color = vec(0.2, 0.8, 1.0, 1.0)
    thickness = 2.0
    moveTo(vec(0.0, 0.0, 0.0))
    lineTo(vec(160.0, 80.0, 0.0))
    lineTo(vec(280.0, 20.0, 0.0))
}
lines(foo, editable = true)
"""

STATIC_LINES_SNIPPET = """\
val staticLine = fline {
    color = vec(1.0, 0.55, 0.2, 1.0)
    thickness = 3.0
    moveTo(vec(0.0, 0.0, 0.0))
    lineTo(vec(80.0, 130.0, 0.0))
    lineTo(vec(180.0, 40.0, 0.0))
    lineTo(vec(300.0, 160.0, 0.0))
}
lines(staticLine, w = 360.0, h = 220.0, fitToSize = true)
"""

SHOW_PLANE_INTERACTIVE_SNIPPET = """\
val ring = fline {
    color = vec(0.42, 0.78, 1.0, 1.0)
    thickness = 2.0
    moveTo(vec(0.0, 0.0, 0.0))
    lineTo(vec(120.0, 40.0, 0.0))
    lineTo(vec(60.0, 150.0, 0.0))
    lineTo(vec(0.0, 0.0, 0.0))
}
val sites = pointCloudFLine(listOf(vec(0.0, 0.0), vec(120.0, 40.0), vec(60.0, 150.0)))

// Twice, because a docs animation is `animate { showPlane(...) }` — a new title into the same
// channel every frame. The viewer must update its chrome in place and not rebuild the shell, which
// would re-bind the pointer handlers and start a second resize watcher per frame.
showPlane(
    listOf(ring, sites),
    title = "first frame",
    caption = "replaced by the next call",
    width = 360,
    height = 260,
)
showPlane(
    listOf(ring, sites),
    title = "show plane regression",
    caption = "three sites, one closed ring",
    width = 360,
    height = 260,
)
"""

# `Box.showPlane` used to freeze its figure into a static card, which cost it everything the live
# `lines` viewer does: no panning, no wheel zoom, no double-click-to-refit. It now emits the viewer's
# own `afield-lines-output` wrapper and carries its title, caption and card styling across as data
# attributes. Both halves have to hold at once, which is what this checks:
#
#  - the chrome is really there (title and caption text, the card's background on the shell);
#  - the picture is the still, exactly — the figure is pre-fitted into its 360x260 frame and hands
#    that frame over as its bounds, so the viewer's opening transform must be the identity. A figure
#    that opens at any other scale means the two paths have drifted, and an animation calling
#    `showPlane` per frame would jitter;
#  - the gestures work, and double-click puts the view back to that identity.
SHOW_PLANE_INTERACTIVE_JS = r"""
const delay = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String((event.error && (event.error.stack || event.error.message)) || event.message || event));
window.addEventListener("error", onError);

const numbers = (transform) => String(transform || "")
  .replace(/[^0-9eE+\-.]+/g, " ")
  .trim()
  .split(/\s+/)
  .map(Number)
  .filter((value) => Number.isFinite(value));

try {
  let shell = null;
  const deadline = Date.now() + 30000;
  while (!shell && Date.now() < deadline) {
    shell = document.querySelector(".afield-lines-output-shell");
    if (!shell) await delay(200);
  }
  if (!shell) return { ok: false, reason: "showPlane never produced a lines viewer shell", errors };

  const contentRoot = shell.parentElement;
  const viewport = shell.querySelector(".afield-lines-output-viewport");
  const group = shell.querySelector(".nested-svg-stage > g");
  const titleNode = shell.querySelector(".afield-lines-output-title");
  const captionNode = shell.querySelector(".afield-lines-output-caption");
  if (!viewport || !group || !titleNode || !captionNode) {
    return { ok: false, reason: "the viewer is missing its viewport, stage or chrome", errors };
  }

  const shellStyle = getComputedStyle(shell);
  // One viewer for both frames: the second showPlane retitled this shell rather than making another.
  const shellCount = document.querySelectorAll(".afield-lines-output-shell").length;
  const viewportBox = viewport.getBoundingClientRect();
  const opening = numbers(group.getAttribute("transform"));
  const result = {
    title: (titleNode.textContent || "").trim(),
    caption: (captionNode.textContent || "").trim(),
    titleVisible: getComputedStyle(titleNode).display !== "none",
    captionVisible: getComputedStyle(captionNode).display !== "none",
    // The card, not the bare viewport: `planeFigureHtml`'s own border and gradient, applied here.
    cardBorderTop: shellStyle.borderTopWidth,
    cardHasBackdrop: shellStyle.backgroundImage !== "none" || shellStyle.backgroundColor !== "rgba(0, 0, 0, 0)",
    autoSizeMode: contentRoot ? contentRoot.dataset.afieldAutoSizeMode || "" : "",
    shellCount,
    viewportWidth: Math.round(viewportBox.width),
    viewportHeight: Math.round(viewportBox.height),
    pathCount: group.querySelectorAll("path").length,
    circleCount: group.querySelectorAll("circle").length,
    opening,
  };

  // Wheel up over the middle of the picture: zoom in about the cursor.
  viewport.dispatchEvent(new WheelEvent("wheel", {
    deltaY: -120,
    clientX: viewportBox.left + viewportBox.width / 2,
    clientY: viewportBox.top + viewportBox.height / 2,
    bubbles: true,
    cancelable: true,
  }));
  await delay(120);
  result.zoomed = numbers(group.getAttribute("transform"));

  // Drag to pan. `setPointerCapture` only accepts a live pointer id, so it is stubbed for the
  // synthetic sequence — capture is not what is under test, the translation it protects is.
  const capture = viewport.setPointerCapture;
  viewport.setPointerCapture = () => {};
  try {
    const at = (type, x, y) => viewport.dispatchEvent(new PointerEvent(type, {
      pointerId: 7,
      button: 0,
      buttons: type === "pointerup" ? 0 : 1,
      clientX: x,
      clientY: y,
      bubbles: true,
      cancelable: true,
    }));
    const startX = viewportBox.left + 40;
    const startY = viewportBox.top + 40;
    at("pointerdown", startX, startY);
    at("pointermove", startX + 55, startY + 25);
    at("pointerup", startX + 55, startY + 25);
  } finally {
    viewport.setPointerCapture = capture;
  }
  await delay(120);
  result.panned = numbers(group.getAttribute("transform"));

  // Double-click refits, which for a figure means back to the still.
  viewport.dispatchEvent(new MouseEvent("dblclick", { bubbles: true, cancelable: true }));
  await delay(200);
  result.refitted = numbers(group.getAttribute("transform"));

  const identity = (t) => t.length === 6 &&
    Math.abs(t[0] - 1) < 0.01 &&
    Math.abs(t[3] - 1) < 0.01 &&
    Math.abs(t[4]) < 0.51 &&
    Math.abs(t[5]) < 0.51;

  result.errors = errors;
  result.ok = result.shellCount === 1 &&
    result.title === "show plane regression" &&
    result.caption === "three sites, one closed ring" &&
    result.titleVisible &&
    result.captionVisible &&
    result.cardHasBackdrop &&
    result.cardBorderTop === "1px" &&
    result.autoSizeMode === "content" &&
    result.viewportWidth === 360 &&
    result.viewportHeight === 260 &&
    result.pathCount > 0 &&
    result.circleCount === 3 &&
    identity(result.opening) &&
    result.zoomed.length === 6 && result.zoomed[0] > result.opening[0] + 0.05 &&
    result.panned.length === 6 &&
    Math.abs(result.panned[4] - (result.zoomed[4] + 55)) < 1.0 &&
    Math.abs(result.panned[5] - (result.zoomed[5] + 25)) < 1.0 &&
    identity(result.refitted) &&
    errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

CONTROLLER_STACK_AUTO_SNIPPET = """\
val stackControllerBox = afield.document.graph.Box.context.get()!!
val stackControllerSource = "0.25 0.5 0.75 1 vec4"
controlGroup("controls") {
    slider("ordinary gain", min = 0.0, max = 1.0, initialValue = 0.5) { }
}
val stackControllerCompile = afield.lang.stacksl.StackAutoNumbers.compileLive(
    "tabletTone", stackControllerSource, "sampleTexture", null)!!
check(stackControllerCompile.second.ok)
afield.lang.stacksl.StackAutoNumbers.compiled(stackControllerBox, "tabletTone", stackControllerSource,
    null, stackControllerCompile.second.analysis.danglingWires)
val stackControllerProbe: () -> Unit = {
    val value = afield.lang.stacksl.StackAutoNumbers.value(stackControllerBox, "tabletTone", 0)
    display("callback probe", "<div id='stack-controller-value'>$value</div>")
}
stackControllerProbe()
val stackControllerTimer = java.util.Timer("stack-controller-probe", true)
stackControllerTimer.scheduleAtFixedRate(object : java.util.TimerTask() {
    var count = 0
    override fun run() {
        if (++count > 200) { stackControllerTimer.cancel(); return }
        stackControllerProbe()
    }
}, 150L, 150L)
"""

CONTROLLER_STACK_AUTO_JS = r"""
const delay = ms => new Promise(resolve => setTimeout(resolve,ms));
const box = (window.selectedList || [])[0] || [...document.querySelectorAll('.box')].at(-1);
if (!box) return {ok:false,reason:'No StackSL fixture box'};
window.selectBox(box); window.selectionContextChanged?.();
await delay(500);
const frame = document.createElement('iframe');
frame.id='__stack_controller_preview';
frame.src='/controllers?page=outputs&file='+encodeURIComponent(new URL(location.href).searchParams.get('file')||'scratch');
frame.style.cssText='position:fixed;inset:12px;width:820px;height:1050px;border:0;z-index:2147483000;background:#050505';
document.getElementById(frame.id)?.remove();document.body.appendChild(frame);
await new Promise(resolve=>frame.addEventListener('load',resolve,{once:true}));
const doc=frame.contentDocument;
const outputFrame=channel=>doc.querySelector(`[data-channel='${channel}'] iframe:not(.phone-output-frame-pending)`);
const card=()=>outputFrame('stack.auto numbers');
const probe=()=>Number(outputFrame('callback probe')?.contentDocument?.querySelector('#stack-controller-value')?.textContent);
const waitFor=async test=>{for(let i=0;i<120;i++){if(test())return true;await delay(100);}return false;};
if(!await waitFor(()=>card()?.contentWindow?.updateFieldSlider && card()?.contentDocument?.querySelector('.field-slider[data-knob]') && probe()===0.25))
 return {ok:false,reason:'Real StackSL card/runtime/probe did not load',state:doc.querySelector('#outputs-state')?.textContent};
const f=card();
const sliders=[...f.contentDocument.querySelectorAll('.field-slider[data-knob]')];
const slider=sliders[0];
const track=slider.querySelector('.slider-track');
const styled=f.contentWindow.getComputedStyle(track).stroke!=='none';
f.contentWindow.updateFieldSlider(slider,0.65,{send:true});
const sliderReachedSlot=await waitFor(()=>Math.abs(probe()-0.65)<1e-6);
f.contentDocument.querySelector('button[data-act=reset]').click();
const resetReachedSlot=await waitFor(()=>Math.abs(probe()-0.25)<1e-6);
await delay(700);
const current=card();
const text=current.contentDocument.body.textContent;
const sourceButton=current.contentDocument.querySelector('button[data-act=source]');
const sourceEditor=window.monaco.editor.getEditors()[0];
sourceEditor.setPosition({lineNumber:sourceEditor.getModel().getLineCount(),column:1});
sourceButton?.click();
const sourceRevealed=await waitFor(()=>window.currentSelectedProperty==='code' &&
 window.monaco.editor.getEditors()[0]?.getPosition()?.lineNumber===2);
const result={sliderCount:sliders.length,styled,sliderReachedSlot,resetReachedSlot,
 hasSourceButton:!!sourceButton,sourceRevealed,
 nativeControls:doc.querySelectorAll('#outputs-controls .phone-control').length,
 duplicateNativeOutput:!!doc.querySelector('[data-channel=controls]'),
 hasReset:!!current.contentDocument.querySelector('button[data-act=reset]'),
 hasKeys:!!current.contentDocument.querySelector('.slotkeys'),
 repeatedShaderCopy:text.includes('the window shows your whole shader'),
 repeatedKeysCopy:text.includes('A key keeps every number at once.')};
result.ok=result.sliderCount===4 && styled && sliderReachedSlot && resetReachedSlot && result.hasSourceButton && sourceRevealed &&
 result.nativeControls===1 && !result.duplicateNativeOutput && result.hasReset && result.hasKeys &&
 !result.repeatedShaderCopy && !result.repeatedKeysCopy;
current.closest('.phone-output-card').scrollIntoView({block:'start'});
return result;
"""

CONTROLLER_LIVE_OUTPUT_SNIPPET = """\
controlGroup("controls") {
    slider("gain", min = 0.0, max = 1.0, initialValue = 0.5) { }
}
display("c-stable", "<div id='stable-output'>Unchanged channel</div>")
val controllerRows = (1..80).joinToString("") { "<div style='height:32px'>Output row $it</div>" }
val publishControllerFrame: (Int) -> Unit = { tick ->
    display("a-live", "<div id='live-tick'>$tick</div>" +
        "<div id='nested-scroll' style='height:120px;overflow:auto'>$controllerRows</div>" + controllerRows)
    display("b-script", "<div id='script-tick' data-tick='$tick'></div>" + controllerRows +
        "<script>const tick = $tick; document.getElementById('script-tick').textContent = String(tick * 2);</script>")
}
publishControllerFrame(0)
val controllerTimer = java.util.Timer("controller-output-regression", true)
controllerTimer.scheduleAtFixedRate(object : java.util.TimerTask() {
    var tick = 0
    override fun run() {
        if (++tick > 200) { controllerTimer.cancel(); return }
        publishControllerFrame(tick)
    }
}, 150L, 150L)
"""

CONTROLLER_LIVE_OUTPUT_JS = r"""
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
const box = (window.selectedList || [])[0] || [...document.querySelectorAll('.box')].at(-1);
if (!box) return {ok:false, reason:'No fixture box'};
window.selectBox(box);
window.selectionContextChanged?.();
await delay(500);
const frame = document.createElement('iframe');
frame.id = '__controller_live_output_preview';
frame.style.cssText = 'position:fixed;inset:12px;width:820px;height:650px;border:0;z-index:2147483000;background:#050505';
frame.src = '/controllers?page=outputs&file=' + encodeURIComponent(new URL(location.href).searchParams.get('file') || 'scratch');
document.getElementById(frame.id)?.remove();
document.body.appendChild(frame);
await new Promise(resolve => frame.addEventListener('load', resolve, {once:true}));
const doc = frame.contentDocument;
const currentFrame = channel => doc.querySelector(`[data-channel='${channel}'] iframe:not(.phone-output-frame-pending)`);
const ready = () => ['a-live','b-script','c-stable'].every(channel => {
  const f = currentFrame(channel);
  return f?.contentDocument?.body?.textContent.trim() && f.style.visibility !== 'hidden';
});
for (let i=0; i<100 && !ready(); i++) await delay(100);
if (!ready()) return {ok:false, reason:'Live output channels did not load', state:doc.querySelector('#outputs-state')?.textContent};
const page = doc.querySelector('#outputs-page');
const slider = doc.querySelector('#outputs-controls input[type=range]');
const live = currentFrame('a-live');
const stable = currentFrame('c-stable');
const stableWindow = stable.contentWindow;
const startTick = Number(live.contentDocument.querySelector('#live-tick').textContent);
page.scrollTop = 260;
live.contentWindow.scrollTo(0, 220);
live.contentDocument.querySelector('#nested-scroll').scrollTop = 240;
currentFrame('b-script').contentWindow.scrollTo(0, 200);
const initialPageScroll = page.scrollTop;
let missingVisibleFrames = 0;
const observer = new MutationObserver(() => {
  if (!ready()) missingVisibleFrames++;
});
observer.observe(doc.querySelector('#outputs-list'), {childList:true, subtree:true});
await delay(2300);
observer.disconnect();
const nowLive = currentFrame('a-live');
const script = currentFrame('b-script');
const scriptTick = script.contentDocument.querySelector('#script-tick');
const result = {
  startTick,
  endTick:Number(nowLive?.contentDocument?.querySelector('#live-tick')?.textContent),
  initialPageScroll, pageScroll:page.scrollTop,
  liveScroll:nowLive?.contentWindow.scrollY,
  nestedScroll:nowLive?.contentDocument?.querySelector('#nested-scroll')?.scrollTop,
  scriptedScroll:script.contentWindow.scrollY,
  samePlainFrame:nowLive === live,
  sameStableFrame:currentFrame('c-stable') === stable && stable.contentWindow === stableWindow,
  sameSlider:doc.querySelector('#outputs-controls input[type=range]') === slider,
  scriptExecuted:Number(scriptTick.textContent) === Number(scriptTick.dataset.tick) * 2,
  missingVisibleFrames,
};
result.ok = result.endTick > startTick + 2 && initialPageScroll > 0 &&
  Math.abs(result.pageScroll-initialPageScroll) < 2 && result.liveScroll >= 215 &&
  result.nestedScroll >= 235 && result.scriptedScroll >= 195 && result.samePlainFrame &&
  result.sameStableFrame && result.sameSlider && result.scriptExecuted && missingVisibleFrames === 0;
return result;
"""

CONTROLLER_CONTROL_GROUP_SNIPPET = """\
import afield.math.linalg.Vector2f
import afield.math.linalg.Vector4f

var gain = 0.35
var enabled = true
var label = "alpha"
var velocity = Vector2f(0.25f, -0.5f)
var tint = Vector4f(0.2f, 0.7f, 1.0f, 1.0f)

controlGroup("controls") {
    slider("gain", min = 0.0, max = 1.0, step = 0.01, initialValue = gain, unit = "m/s2") { gain = it }
    checkbox("enabled", initialValue = enabled) { enabled = it }
    stringInput("label", initialValue = label) { label = it }
    vec2Control(
        "velocity",
        initialValue = velocity,
        xRange = -1.0 to 1.0,
        yRange = -1.0 to 1.0,
        step = 0.05
    ) { velocity = it }
    colorPicker("tint", initialValue = tint) { tint = it }
}

display("summary", \"\"\"
<div id="controllers-control-summary" style="padding:14px;background:#18252a;color:#d6fff8;border:1px solid #5ac8b3;">
  native controller controls ready
</div>
\"\"\".trimIndent())
"""

SELECTION_SCREENSHOT_SNIPPET = """\
println("selection screenshot target")
display("main", \"\"\"
<div id="selection-screenshot-output" style="padding:16px;background:#20222d;color:#fff;border:1px solid #8fa7ff;">
  screenshot backdoor target output
</div>
\"\"\".trimIndent())
"""

HISTORY_PANEL_SNIPPET = """\
println("history panel regression")
display("history", \"\"\"
<div id="history-panel-output" style="padding:14px;background:#1b2026;color:#dff3ff;border:1px solid #6fb4dd;">
  history panel output
</div>
\"\"\".trimIndent())
"""

MACRO_TRANSCRIPT_PANEL_SNIPPET = """\
println("macro transcript panel regression")
display("macro", \"\"\"
<div id="macro-transcript-panel-output" style="padding:14px;background:#202018;color:#fff1c2;border:1px solid #d7a84b;">
  macro transcript output
</div>
\"\"\".trimIndent())
"""

MACRO_TRANSCRIPT_PANEL_MACRO = """\
name: ui-regression-panel
description: Browser regression fixture for the macro recorder panel.
operations:
  - create:
      box: ui_regression_macro_box
      name: UI Regression Macro Box
      frame:
        x: 120.0
        y: 120.0
        w: 260.0
        h: 120.0
      properties:
        code: |
          println("macro panel fixture")
  - launch:
      box: ui_regression_macro_box
      property: code
      line: 0
      code: |
        println("macro panel fixture launch")
      singleLine: false
      type: launch
      strand: default
  - wait:
      frames: 1
"""

MACRO_TRANSCRIPT_PANEL_SLOW_MACRO = """\
name: ui-regression-panel-slow
description: Browser regression fixture for macro playback progress delivery.
operations:
  - create:
      box: ui_regression_macro_slow_box
      name: UI Regression Slow Macro Box
      frame:
        x: 420.0
        y: 120.0
        w: 260.0
        h: 120.0
      properties:
        code: |
          println("slow macro fixture")
  - launch:
      box: ui_regression_macro_slow_box
      property: code
      line: 0
      code: |
        println("slow macro fixture launch")
      singleLine: false
      type: launch
      strand: default
  - wait:
      millis: 3000
"""

REMOTE_AR_NAVIGATE_JS = """\
let frame = document.getElementById("remote-ar-regression-frame");
if (!frame) {
  frame = document.createElement("iframe");
  frame.id = "remote-ar-regression-frame";
  frame.title = "Remote AR regression head";
  Object.assign(frame.style, {
    position: "fixed",
    inset: "0",
    width: "100vw",
    height: "100vh",
    border: "0",
    zIndex: "2147483647",
    background: "#000"
  });
  document.body.appendChild(frame);
}
const destination = `${location.origin}/extensions/remote_ar/index.html?selftest=1&debug=1`;
await new Promise((resolve) => {
  frame.addEventListener("load", resolve, {once: true});
  frame.src = destination;
});
return {ok: true, destination, readyState: frame.contentDocument?.readyState || null};
"""

REMOTE_AR_ASSERT_JS = """\
const remoteFrame = document.getElementById("remote-ar-regression-frame");
const remoteDocument = remoteFrame?.contentDocument;
const status = remoteDocument?.getElementById("field-remote-status");
const deadline = Date.now() + 15000;
while (!status?.dataset?.selfTestReport && Date.now() < deadline) {
  await new Promise((resolve) => setTimeout(resolve, 100));
}
const report = status?.dataset?.selfTestReport ? JSON.parse(status.dataset.selfTestReport) : null;
const executionCount = Number(status?.dataset?.executionCount || 0);
const executionValue = remoteDocument?.documentElement?.dataset?.remoteExecution || null;
const failedChecks = (report?.results || []).filter((item) => !item.ok).map((item) => item.name);
const line = remoteFrame?.contentWindow?.stage?.f;
const lineNodes = line?.nodes?.length || 0;
const lineDrawRange = line?.stroke?.geometry?.drawRange?.count || 0;
const inputSurface = remoteDocument?.elementFromPoint(
  (remoteFrame?.clientWidth || 0) / 2,
  (remoteFrame?.clientHeight || 0) / 2
);
const inputSurfaceBound = inputSurface?.dataset?.fieldRemoteInput === "true";
remoteDocument?.querySelector("a-scene")?.pause?.();
const canvas = remoteDocument?.querySelector("canvas");
if (canvas) canvas.style.display = "none";
if (status) {
  status.textContent += `\npointer input ${lineNodes >= 2 && lineDrawRange > 0 ? "pass" : "fail"} / ${lineNodes} nodes`;
  const evidence = document.adoptNode(status);
  evidence.id = "remote-ar-regression-evidence";
  Object.assign(evidence.style, {
    display: "block",
    position: "fixed",
    top: "24px",
    left: "24px",
    zIndex: "2147483647",
    padding: "14px 16px",
    border: "1px solid #fff",
    background: "#000",
    color: "#fff",
    font: "14px/1.5 Iosevka, monospace",
    whiteSpace: "pre"
  });
  document.body.appendChild(evidence);
  remoteFrame.style.display = "none";
}
return {
  ok: remoteDocument?.documentElement?.dataset?.fieldRemoteSelfTest === "pass" &&
    report?.ok === true &&
    executionCount >= 1 &&
    executionValue === "42" &&
    inputSurfaceBound &&
    lineNodes >= 2 &&
    lineDrawRange > 0,
  reason: failedChecks.length ? `failed head checks: ${failedChecks.join(", ")}` :
    `selfTest=${remoteDocument?.documentElement?.dataset?.fieldRemoteSelfTest || "missing"}, executionCount=${executionCount}, executionValue=${executionValue}, inputSurface=${inputSurface?.tagName || "missing"}, inputSurfaceBound=${inputSurfaceBound}, lineNodes=${lineNodes}, lineDrawRange=${lineDrawRange}`,
  aframe: report?.snapshot?.aframe || null,
  three: report?.snapshot?.three || null,
  executionCount,
  executionValue,
  inputSurface: inputSurface?.tagName || null,
  inputSurfaceBound,
  lineNodes,
  lineDrawRange,
  checks: report?.results || []
};
"""

REMOTE_AR_SINGLE_ERROR_JS = """\
const deadline = Date.now() + 5000;
let errors = [];
while (Date.now() < deadline) {
  errors = Array.from(document.querySelectorAll(".execution_output.error"));
  if (errors.length) break;
  await new Promise((resolve) => setTimeout(resolve, 50));
}
const messages = errors.map((element) => (element.textContent || "").trim());
document.getElementById("remote-ar-regression-frame")?.remove();
return {
  ok: errors.length === 1 && /<<internal>>:1:/.test(messages[0] || ""),
  reason: `expected one line-1 syntax error, found ${errors.length}: ${messages.join(" | ")}`,
  count: errors.length,
  messages
};
"""

REMOTE_AR_EMBED_ASSERT_JS = """\
const frame = document.querySelector("iframe.field-remote-ar-head");
const remoteDocument = frame?.contentDocument;
const status = remoteDocument?.getElementById("field-remote-status");
const deadline = Date.now() + 20000;
while (!status?.dataset?.selfTestReport && Date.now() < deadline) {
  await new Promise((resolve) => setTimeout(resolve, 100));
}
const report = status?.dataset?.selfTestReport ? JSON.parse(status.dataset.selfTestReport) : null;
const selfTest = remoteDocument?.documentElement?.dataset?.fieldRemoteSelfTest || "missing";
const connection = status?.dataset?.state || null;
const failedChecks = (report?.results || []).filter((item) => !item.ok).map((item) => item.name);
return {
  ok: !!frame &&
    selfTest === "pass" &&
    report?.ok === true &&
    !!report?.snapshot?.aframe &&
    !!report?.snapshot?.three,
  reason: !frame ? "no iframe.field-remote-ar-head found in the box output pane" :
    (failedChecks.length ? `failed head checks: ${failedChecks.join(", ")}` :
      `selfTest=${selfTest}, aframe=${report?.snapshot?.aframe}, three=${report?.snapshot?.three}, connection=${connection}`),
  selfTest,
  connection,
  aframe: report?.snapshot?.aframe || null,
  three: report?.snapshot?.three || null,
  websocketOpen: report?.snapshot?.websocketOpen ?? null,
  checks: report?.results || []
};
"""

MACRO_TRANSCRIPT_PANEL_BATCH_MACRO = """\
name: ui-regression-panel-batch
description: Browser regression fixture for macro launch batch completion.
# The 1.2 s sleep lives in box A's own code: since 275522630 a whole-box launch runs the box's
# current code and ignores a `code:` on the op, so a sleep there never ran.
operations:
  - create:
      box: ui_regression_macro_batch_a
      name: UI Regression Batch Macro A
      frame:
        x: 120.0
        y: 280.0
        w: 260.0
        h: 120.0
      properties:
        code: |
          Thread.sleep(1200)
          println("batch macro fixture a")
  - create:
      box: ui_regression_macro_batch_b
      name: UI Regression Batch Macro B
      frame:
        x: 420.0
        y: 280.0
        w: 260.0
        h: 120.0
      properties:
        code: |
          println("batch macro fixture b")
  - launch:
      box: ui_regression_macro_batch_a
      property: code
      line: 0
      singleLine: false
      type: launch
      strand: default
  - launch:
      box: ui_regression_macro_batch_b
      property: code
      line: 0
      singleLine: false
      type: launch
      strand: default
  - wait:
      millis: 1
"""

INLINE_VISUALIZERS_SNIPPET = """\
var tick = 0.0

val arp = noteProcess {
    val chord = listOf(48, 55, 60, 64)
    var step = 0
    while (true) {
        note(
            pitch = chord[step % chord.size],
            duration = 0.18,
            velocity = 0.85,
            label = "n$step"
        )
        rest(0.25)
        step++
    }
}

println("inline visualizers ready")

var playhead = 0.0

loop {
    tick += 0.4
    val value = sin(tick * 0.22) * 0.7 +
        cos(tick * 0.11) * 0.2 +
        tick * 0.01

    __m("histogram").histogram(value, dur = 96)
    __m("trail").history(value, dur = 48)
    __m("summary").stats(value, dur = 48)
    __m("arp").pianoRoll(arp.at(playhead), widthPx = 480, heightPx = 96)
    playhead += 0.08
    frame()
}
"""

EDITOR_SYNC_INITIAL_SNIPPET = """\
println("editor sync initial")
"""

OUTPUT_AREA_BASICS_SNIPPET = """\
display("main", \"\"\"
<div id="ui-output-basic" data-state="first">
  first output should be replaced
</div>
\"\"\".trimIndent())

display("main", \"\"\"
<div id="ui-output-basic" data-state="second" style="padding:16px;background:#10242d;color:#7ee7ff;border:1px solid #49c7e8;font-family:system-ui,sans-serif;">
  output replacement ok
  <span id="ui-output-token">token-42</span>
</div>
<script>
  window.__uiOutputScriptRan = (window.__uiOutputScriptRan || 0) + 1;
  document.body.setAttribute("data-ui-output-script-ran", String(window.__uiOutputScriptRan));
</script>
\"\"\".trimIndent())
"""

# `afield.lang.morpho` is not in Field's REPL intro, so `MorphoCircuit` is an unresolved reference that the
# error panel can genuinely fix with an import (see COMPLETION_OWN_IMPORT_SNIPPET for the other half of
# that property). The constructor is private, so the fixture only names the type.
ERROR_FIX_IMPORT_SNIPPET = """\
val c: MorphoCircuit? = null
println("morpho import probe " + c)
"""

# Applying an "add import" error fix writes `import foo.bar` at the top of the box. Writing it is not
# enough: until that line is *executed*, the box's KotlinInterface2 has never seen the import, so
# re-running the code that failed fails again and the user has to go to the top of the box, run the
# import by hand, and come back down. This drives the real Apply button and then re-runs ONLY the line
# that failed — the import line is deliberately left out of the fragment, so a pass cannot come from
# re-running the import along with it.
ERROR_FIX_IMPORT_EXECUTES_JS = r"""
const delay = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const ed = window.globalEditor;
if (!ed) return { ok: false, reason: "globalEditor missing" };
const model = ed.getModel();
if (!model) return { ok: false, reason: "editor has no model" };

const FQN = "afield.lang.morpho.MorphoCircuit";
const TARGET = "val c: MorphoCircuit? = null";

const fixRows = () => Array.from(document.querySelectorAll(".field-fix-suggestions .field-fix-row"));
const applyButtonFor = (fqn) => {
  for (const row of fixRows()) {
    const label = row.querySelector(".field-fix-label");
    if (label && String(label.textContent || "").trim() === fqn) return row.querySelector(".field-fix-apply");
  }
  return null;
};
const lineContaining = (needle) => {
  for (let i = 1; i <= model.getLineCount(); i++) {
    if (model.getLineContent(i).includes(needle)) return i;
  }
  return -1;
};
const domErrors = () =>
  Array.from(document.querySelectorAll(".execution_output.error")).map((node) => (node.textContent || "").trim());

// The failed run's error output, and the fix rows under it, arrive asynchronously.
let apply = null;
const applyDeadline = Date.now() + 30000;
while (!apply && Date.now() < applyDeadline) {
  apply = applyButtonFor(FQN);
  if (!apply) await delay(200);
}
if (!apply) {
  return {
    ok: false,
    reason: "no 'add import' fix row for " + FQN + " under the error output",
    offered: fixRows().map((row) => (row.textContent || "").trim()),
    domErrors: domErrors(),
  };
}

// Watch what the engine actually answers, so the assertion is about the box's KotlinInterface2 and not
// about whatever the DOM happens to look like afterwards.
const seen = [];
const originalHandleOutput = window.handleOutput;
window.handleOutput = function (payload, message, uid) {
  try {
    seen.push({ kind: payload && payload.kind, html: String((payload && payload.html) || ""), line: payload && payload.line });
  } catch (ignored) {}
  return originalHandleOutput.apply(this, arguments);
};

try {
  apply.click();
  await delay(500);

  const afterApply = model.getValue();
  if (!afterApply.includes("import " + FQN)) {
    return { ok: false, reason: "Apply did not write the import line", text: afterApply };
  }

  const importLine = lineContaining("import " + FQN);
  const targetLine = lineContaining(TARGET);
  if (targetLine < 0) return { ok: false, reason: "the line that failed is gone from the model", text: afterApply };
  if (importLine === targetLine) {
    return { ok: false, reason: "import and failing code share a line, so re-running the line would be vacuous", text: afterApply };
  }

  // Let the import execution the click kicked off reach the engine.
  await delay(3000);

  seen.length = 0;
  ed.focus();
  ed.setSelection({
    startLineNumber: targetLine,
    startColumn: 1,
    endLineNumber: targetLine,
    endColumn: model.getLineMaxColumn(targetLine),
  });
  const action = ed.getAction("execute-fragment") ||
    (ed.afieldActionMetadata && ed.afieldActionMetadata["execute-fragment"]);
  if (!action || typeof action.run !== "function") {
    return { ok: false, reason: "the editor has no execute-fragment action" };
  }
  await action.run(ed);

  const runDeadline = Date.now() + 60000;
  const spoke = () => seen.some((item) => item.html.length > 0);
  while (Date.now() < runDeadline && !spoke()) await delay(200);

  const failed = seen.filter((item) => item.kind !== "normal" && item.kind !== "ok" && item.html.length > 0);
  if (!spoke()) {
    return { ok: false, reason: "re-running the line that failed produced no output at all", seen, domErrors: domErrors() };
  }
  if (failed.length) {
    return {
      ok: false,
      reason: "re-running the line still failed, so the applied import never reached the box's engine: " +
        failed.map((item) => item.html).join(" | ").slice(0, 400),
      seen,
      domErrors: domErrors(),
    };
  }
  return { ok: true, importLine, targetLine, outputs: seen.slice(0, 4), domErrors: domErrors() };
} finally {
  window.handleOutput = originalHandleOutput;
}
"""

COMMAND_PALETTE_THIS_BINDING_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const ed = window.globalEditor;
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
try {
  if (!ed) return { ok: false, reason: "globalEditor missing", errors };
  ed.focus();
  window.__uiRegressionActionThis = null;
  window.__uiRegressionActionRan = false;
  ed.addAction({
    id: "ui-regression-this-binding",
    label: "UI Regression This Binding",
    run: function(editorArg) {
      window.__uiRegressionActionThis = this && this.id;
      window.__uiRegressionActionRan = true;
      if (!editorArg || editorArg !== ed) throw new Error("editor argument was not the active editor");
      ed.focus();
    },
  });
  window.openFieldCommandPalette({ includeEditor: true, editor: ed });
  await delay(250);
  const input = document.querySelector(".afield-palette-input");
  if (!input) return { ok: false, reason: "palette input missing", errors };
  input.value = "ui regression this binding";
  input.dispatchEvent(new Event("input", { bubbles: true }));
  await delay(250);
  const rows = [...document.querySelectorAll(".afield-palette-row")].map(row => row.textContent.trim());
  input.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true, cancelable: true }));
  await delay(250);
  const palette = document.querySelector(".afield-palette");
  const result = {
    ran: !!window.__uiRegressionActionRan,
    thisId: window.__uiRegressionActionThis,
    rows: rows.slice(0, 5),
    focus: ed.hasTextFocus(),
    paletteVisible: palette ? getComputedStyle(palette).display !== "none" : null,
    errors,
  };
  result.ok = result.ran &&
    result.thisId === "ui-regression-this-binding" &&
    result.focus === true &&
    result.paletteVisible === false &&
    result.errors.length === 0;
  if (result.ok) {
    window.openFieldCommandPalette({ includeEditor: true, editor: ed });
    await delay(150);
    const captureInput = document.querySelector(".afield-palette-input");
    if (captureInput) {
      captureInput.value = "ui regression this binding";
      captureInput.dispatchEvent(new Event("input", { bubbles: true }));
      await delay(200);
    }
    const capturePalette = document.querySelector(".afield-palette");
    result.capturePaletteVisible = !!captureInput && !!capturePalette && getComputedStyle(capturePalette).display !== "none";
    result.ok = result.ok && result.capturePaletteVisible;
  }
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

MONACO_CONTEXT_MENU_ACTIONS_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
try {
  const ed = window.globalEditor;
  if (!ed) return { ok: false, reason: "globalEditor missing", errors };
  const contextMenu = typeof ed.getContribution === "function"
    ? ed.getContribution("editor.contrib.contextmenu")
    : null;
  if (!contextMenu || typeof contextMenu.showContextMenu !== "function") {
    return { ok: false, reason: "Monaco context-menu contribution missing", errors };
  }
  contextMenu.showContextMenu();
  await delay(200);
  const contextRoot = document.querySelector(".shadow-root-host")?.shadowRoot || document;
  const labels = [...contextRoot.querySelectorAll(".context-view .action-label, .monaco-menu .action-label")]
    .filter((node) => {
      const rect = node.getBoundingClientRect();
      const style = getComputedStyle(node);
      return rect.width > 0 && rect.height > 0 && style.visibility !== "hidden" && style.display !== "none";
    })
    .map((node) => node.textContent.replace(/\s+/g, " ").trim())
    .filter(Boolean);

  const counts = new Map();
  for (const label of labels) counts.set(label, (counts.get(label) || 0) + 1);
  const duplicates = [...counts.entries()]
    .filter(([label, count]) => count > 1 && (label === "Go to Paired Shader Definition" || label.startsWith("Edit: ")))
    .map(([label, count]) => ({ label, count }));
  const editLabels = labels.filter((label) => label.startsWith("Edit: "));
  // monacoPropertyNames, read from BootstrapMonacoInit.kt when this file is generated.
  const propertyIds = __MONACO_PROPERTY_NAMES__.map((property) => `switch-property-${property}`);
  const fieldActionIds = ["paired-shader-definition", ...propertyIds];
  const fieldActions = ed && typeof ed.getAction === "function"
    ? fieldActionIds
      .map((id) => {
        const action = ed.getAction(id);
        return action ? { requestedId: id, id: String(action.id || ""), label: String(action.label || "") } : null;
      })
      .filter(Boolean)
    : [];
  const actionCounts = new Map();
  for (const action of fieldActions) actionCounts.set(action.requestedId, (actionCounts.get(action.requestedId) || 0) + 1);
  const actionDuplicates = [...actionCounts.entries()]
    .filter(([_id, count]) => count > 1)
    .map(([id, count]) => ({ id, count }));
  const propertyHandleCount = ed && ed.afieldPropertyActionDisposables
    ? ed.afieldPropertyActionDisposables.length
    : 0;
  const result = {
    menuVisible: labels.length > 0,
    labels: labels.slice(0, 80),
    editLabelCount: editLabels.length,
    duplicates,
    fieldActionCount: fieldActions.length,
    missingActions: fieldActionIds.filter((id) => !actionCounts.has(id)),
    propertyHandleCount,
    actionDuplicates,
    errors,
  };
  result.ok = result.menuVisible &&
    editLabels.length > 0 &&
    duplicates.length === 0 &&
    actionDuplicates.length === 0 &&
    fieldActions.length === fieldActionIds.length &&
    propertyHandleCount === propertyIds.length &&
    errors.length === 0;
  if (!result.ok && fieldActions.length === 0) result.reason = "Monaco editor actions were not available";
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

OUTPUT_AREA_BASICS_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 8000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(75);
  }
  return predicate();
};
try {
  const boxes = [...document.querySelectorAll(".box")];
  const selected = window.currentSelectedCode && window.currentSelectedCode[0] ? window.currentSelectedCode[0] : null;
  const box = selected ||
    (window.selectedList && window.selectedList[0]) ||
    boxes.find((candidate) => String(candidate.textContent || "").includes("OutputAreaBasicsRegression")) ||
    boxes.at(-1) ||
    null;
  const uid = box ? (box.uid || box.getAttribute("uid") || box.getAttribute("data-uid") || "") : "";
  if (!box || !uid) return { ok: false, reason: "box not found", uid, boxCount: boxes.length, errors };

  if (typeof window.selectBox === "function") window.selectBox(box);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();

  const outputArea = await waitFor(() => box.querySelector(".outputArea"), 6000);
  const contain = outputArea && outputArea.querySelector(".disclosure-group");
  const inter = contain && typeof window.disclosureInterface === "function" ? window.disclosureInterface(contain) : null;
  await waitFor(() => contain && contain.querySelectorAll(".disclosure").length > 0, 6000);
  if (outputArea) {
    outputArea.style.visibility = "visible";
    outputArea.style.height = "auto";
  }
  const ids = contain ? [...contain.querySelectorAll(".disclosure")].map((node) => node.__disclosureId || "") : [];
  if (inter && typeof inter.open === "function") {
    ids.forEach((id) => id && inter.open(id));
  }
  await delay(250);

  const marker = box.querySelector("#ui-output-basic");
  const markers = box.querySelectorAll("#ui-output-basic");
  const token = box.querySelector("#ui-output-token");
  const content = marker ? marker.closest(".disclosure-content") : null;
  const outputRect = outputArea ? outputArea.getBoundingClientRect() : { width: 0, height: 0 };
  const contentRect = content ? content.getBoundingClientRect() : { width: 0, height: 0 };
  const text = content ? String(content.textContent || "") : "";
  const fieldErrors = [...box.querySelectorAll(".error, .field-error")].map((node) => String(node.textContent || "").trim()).filter(Boolean);
  const scriptRuns = Number(document.body.getAttribute("data-ui-output-script-ran") || window.__uiOutputScriptRan || 0);

  const result = {
    uid,
    ids,
    disclosureCount: contain ? contain.querySelectorAll(".disclosure").length : 0,
    markerCount: markers.length,
    markerState: marker ? marker.getAttribute("data-state") : "",
    tokenText: token ? token.textContent : "",
    hasFirstText: text.includes("first output should be replaced"),
    hasSecondText: text.includes("output replacement ok"),
    scriptRuns,
    outputWidth: Math.round(outputRect.width || 0),
    outputHeight: Math.round(outputRect.height || 0),
    contentWidth: Math.round(contentRect.width || 0),
    contentHeight: Math.round(contentRect.height || 0),
    fieldErrors,
    errors,
  };
  result.ok = result.disclosureCount >= 1 &&
    result.markerCount === 1 &&
    result.markerState === "second" &&
    result.tokenText === "token-42" &&
    result.hasSecondText &&
    !result.hasFirstText &&
    result.scriptRuns > 0 &&
    result.contentWidth > 0 &&
    result.contentHeight > 0 &&
    result.fieldErrors.length === 0 &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

H2_PANEL_SIZING_SNIPPET = """\
val rows = (1..40).map { mapOf("index" to it, "label" to "row-$it", "value" to it * it) }
display("explorer", rows.h2)
displayOpen("explorer")
"""

# The `.h2` explorer is the worst case for panel auto-sizing: `data-afield-autosize="off"` plus a
# `width:100%` frame means the panel has nothing to measure but itself, and the frame is stacked
# under its own summary row so its height is not the content height either. Both used to fail
# silently -- a 1040pt box got a 200px panel showing a 192x205 frame -- which is invisible unless
# something asserts the geometry.
VIEWER_PANEL_SIZING_SNIPPET = r"""// A viewer that declares a size. `three` writes a pixel width on the iframe AND passes
// frameWidth/frameHeight into the payload, which threejs_viewer.html republishes as
// `afield-iframe-size`. The panel should end up at that size; today it opens at DEFAULT_W.
import afield.geometry.path.FLine
val f = FLine().moveTo(vec(0.0, 0.0, 0.0)).lineTo(vec(1.0, 0.6, 0.3))
f.color = vec(0.4, 0.8, 1.0, 0.9)
f.pointed = true
f.pointSize = 2.0
three(channel = "viewerpanel", name = "viewerpanel", width = 900, height = 520) { lines(listOf(f)) }
println("VIEWER_PANEL_READY")
"""

VIEWER_PANEL_SIZING_JS = r"""const delay = (ms) => new Promise(r => setTimeout(r, ms));
const errors = [];
const onError = (e) => errors.push(String(e.error && (e.error.stack || e.error.message) || e.message || e));
window.addEventListener("error", onError);
const waitFor = async (p, timeoutMs = 12000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) { const v = p(); if (v) return v; await delay(100); }
  return p();
};
try {
  const box = [...document.querySelectorAll(".box")]
    .find(c => String(c.textContent || "").includes("ViewerPanelSizingRegression"))
    || [...document.querySelectorAll(".box")].at(-1);
  if (!box) return { ok: false, reason: "box not found", errors };
  const outputArea = await waitFor(() => box.querySelector(".outputArea"), 8000);
  if (outputArea) { outputArea.style.visibility = "visible"; outputArea.style.height = "auto"; }
  const frame = await waitFor(() => box.querySelector("iframe[src*='/threejs?uid=']"), 12000);
  if (!frame) return { ok: false, reason: "viewer iframe never appeared", errors };
  const panel = frame.closest(".disclosure");
  // The viewer reports its size over a socket, so wait for the dataset rather than a fixed delay.
  await waitFor(() => parseFloat(frame.dataset.afieldIntrinsicWidth || "0") > 0, 12000);
  await delay(1200);
  const declaredW = parseFloat(frame.dataset.afieldIntrinsicWidth || "0") || 0;
  const declaredH = parseFloat(frame.dataset.afieldIntrinsicHeight || "0") || 0;
  const panelRect = panel.getBoundingClientRect();
  const result = {
    declaredW, declaredH,
    panelWidth: Math.round(panelRect.width),
    panelHeight: Math.round(panelRect.height),
    errors,
  };
  // A viewer that states a size should get it. 480x174 is DEFAULT_W/DEFAULT_H plus the header --
  // the size a panel has when nothing ever sized it. See dev_docs/OUTPUT_PANEL_SIZING.md.
  result.panelHonoursDeclared = declaredW > 0 &&
    result.panelWidth >= declaredW - 40 &&
    result.panelHeight >= declaredH - 60;
  result.notStuckAtDefault = !(result.panelWidth === 480 && result.panelHeight === 174);
  result.ok = result.panelHonoursDeclared && result.notStuckAtDefault && result.errors.length === 0;
  if (!result.ok) {
    result.reason = !result.notStuckAtDefault
      ? `panel is stuck at the ${result.panelWidth}x${result.panelHeight} default; the viewer declared ${declaredW}x${declaredH}`
      : `panel ${result.panelWidth}x${result.panelHeight} does not honour the declared ${declaredW}x${declaredH}`;
  }
  return result;
} finally { window.removeEventListener("error", onError); }
"""

H2_PANEL_SIZING_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 12000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(100);
  }
  return predicate();
};
try {
  const box = [...document.querySelectorAll(".box")]
    .find((candidate) => String(candidate.textContent || "").includes("H2PanelSizingRegression"))
    || (window.selectedList && window.selectedList[0])
    || [...document.querySelectorAll(".box")].at(-1);
  if (!box) return { ok: false, reason: "box not found", errors };

  const outputArea = await waitFor(() => box.querySelector(".outputArea"), 8000);
  if (outputArea) {
    outputArea.style.visibility = "visible";
    outputArea.style.height = "auto";
  }
  const frame = await waitFor(() => box.querySelector(".disclosure .value-viz-h2 > iframe"), 12000);
  if (!frame) return { ok: false, reason: "h2 iframe never appeared", errors };
  const panel = frame.closest(".disclosure");
  const summary = frame.previousElementSibling;

  // Let the auto-size passes settle, then read the geometry the reader actually sees.
  await waitFor(() => {
    const width = frame.getBoundingClientRect().width;
    return width > 0 && Math.abs(width - box.getBoundingClientRect().width) < 40;
  }, 12000);
  await delay(400);

  const boxRect = box.getBoundingClientRect();
  const panelRect = panel.getBoundingClientRect();
  const frameRect = frame.getBoundingClientRect();
  const summaryHeight = summary ? summary.getBoundingClientRect().height : 0;
  const declaredHeight = parseFloat(frame.style.height || "0") || 0;

  const result = {
    boxWidth: Math.round(boxRect.width),
    panelWidth: Math.round(panelRect.width),
    frameWidth: Math.round(frameRect.width),
    frameHeight: Math.round(frameRect.height),
    declaredHeight: Math.round(declaredHeight),
    summaryHeight: Math.round(summaryHeight),
    panelOverflowRight: Math.round(panelRect.right - boxRect.right),
    errors,
  };

  // The panel claims the room the box gives it, and stops there. A frame that measured itself
  // stayed at the 200px header width; a frame given a hardcoded pixel width overflowed a narrow box.
  result.panelTracksBox = result.panelWidth >= result.boxWidth - 24 &&
    result.panelOverflowRight <= 2;
  // The declared frame height is a statement about the frame alone. The panel has to make room for
  // the summary row above it too, so the frame must still get its full height.
  result.frameKeepsDeclaredHeight = result.declaredHeight > 0 &&
    result.frameHeight >= result.declaredHeight - 2;

  result.ok = result.panelTracksBox &&
    result.frameKeepsDeclaredHeight &&
    result.summaryHeight > 0 &&
    result.errors.length === 0;
  if (!result.ok) {
    result.reason = !result.panelTracksBox
      ? `panel ${result.panelWidth}px does not track box ${result.boxWidth}px`
      : !result.frameKeepsDeclaredHeight
        ? `frame ${result.frameHeight}px is shorter than the declared ${result.declaredHeight}px`
        : "unexpected h2 panel geometry";
  }
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

VALUE_VIEWER_PANEL_SIZING_SNIPPET = """\
val values = (1..400).map { it * 3 }
display("values", values.h)
displayOpen("values")
"""

# The value-viewer frame (`upsertLazyValueViewer` in Outputs.kt) is a fill frame whose width lives in
# a CSS class, so it takes the bounding-rect fallback; this is the geometry check it never had.
VALUE_VIEWER_PANEL_SIZING_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 12000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) { const value = predicate(); if (value) return value; await delay(100); }
  return predicate();
};
try {
  const box = [...document.querySelectorAll(".box")]
    .find((candidate) => String(candidate.textContent || "").includes("ValueViewerPanelSizingRegression"))
    || [...document.querySelectorAll(".box")].at(-1);
  if (!box) return { ok: false, reason: "box not found", errors };
  const link = await waitFor(() => box.querySelector("a[data-afield-view-src]"), 12000);
  if (!link) return { ok: false, reason: "the .h output offered no output-area viewer link", errors };
  window.afieldOpenLazyValueInOutputArea(link);
  const frame = await waitFor(() => box.querySelector("iframe.value-viz-output-viewer-frame"), 12000);
  if (!frame) return { ok: false, reason: "value-viewer iframe never appeared", errors };
  const panel = frame.closest(".disclosure");
  await waitFor(() => {
    const width = frame.getBoundingClientRect().width;
    return width > 0 && Math.abs(panel.getBoundingClientRect().width - box.getBoundingClientRect().width) < 40;
  }, 12000);
  await delay(400);
  const boxRect = box.getBoundingClientRect();
  const panelRect = panel.getBoundingClientRect();
  const frameRect = frame.getBoundingClientRect();
  const result = {
    boxWidth: Math.round(boxRect.width),
    panelWidth: Math.round(panelRect.width),
    frameWidth: Math.round(frameRect.width),
    frameHeight: Math.round(frameRect.height),
    panelOverflowRight: Math.round(panelRect.right - boxRect.right),
    fillFrame: typeof window.fieldIsFillWidthIframe === "function" && window.fieldIsFillWidthIframe(frame),
    errors,
  };
  result.panelTracksBox = result.panelWidth >= result.boxWidth - 24 && result.panelOverflowRight <= 2;
  // LAZY_VIEWER_HEIGHT_PX in Outputs.kt; a frame that sized to itself opened as a one-line sliver.
  result.frameHasHeight = result.frameHeight >= 200;
  result.ok = result.fillFrame && result.panelTracksBox && result.frameHasHeight && result.errors.length === 0;
  if (!result.ok) {
    result.reason = !result.fillFrame ? "the value-viewer frame is not recognised as a fill frame"
      : !result.panelTracksBox ? `panel ${result.panelWidth}px does not track box ${result.boxWidth}px`
      : !result.frameHasHeight ? `frame is a ${result.frameHeight}px sliver`
      : "unexpected value-viewer geometry";
  }
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

H2_DOMAIN_EXPLORER_SNIPPET = """\
data class Trail(val id: Int, val x: Double, val y: Double, val label: String, val closed: Boolean)

display("dataclass", Trail(7, 0.25, 0.75, "trail-7", true).h2)
displayOpen("dataclass")
"""

# The other `.h2` regression exercises a LIST -- the shape `.h2` has always handled. This one
# exercises a plain domain object, which until `H2Reflect.kt` fell through the gate and rendered as
# `.h`: no iframe at all. And it asserts the CELLS, not just the geometry, because a domain object
# that reaches the explorer but arrives as a `ScalarSource` shows one column named "value" holding
# one `toString()` row -- indistinguishable from an empty frame at a glance, and exactly what fixing
# the gate alone would have produced. The data class is declared in the box, so this also covers a
# box-compiled type reaching Kotlin reflection at all.
H2_DOMAIN_EXPLORER_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 12000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(100);
  }
  return predicate();
};
try {
  const box = [...document.querySelectorAll(".box")]
    .find((candidate) => String(candidate.textContent || "").includes("H2DomainExplorerRegression"))
    || (window.selectedList && window.selectedList[0])
    || [...document.querySelectorAll(".box")].at(-1);
  if (!box) return { ok: false, reason: "box not found", errors };

  const outputArea = await waitFor(() => box.querySelector(".outputArea"), 8000);
  if (outputArea) {
    outputArea.style.visibility = "visible";
    outputArea.style.height = "auto";
  }

  const frame = await waitFor(() => box.querySelector(".disclosure .value-viz-h2 > iframe"), 12000);
  if (!frame) return { ok: false, reason: "no h2 iframe: a domain object did not engage .h2 at all", errors };

  // Same origin, so the iframe's own DOM is readable -- which is the only way to see whether the
  // explorer drew rows or an empty grid.
  const doc = await waitFor(() => frame.contentDocument, 8000);
  if (!doc) return { ok: false, reason: "iframe document unreachable", errors };

  await waitFor(() => {
    const text = String(doc.body && doc.body.innerText || "");
    return /trail-7/.test(text) ? text : null;
  }, 15000);

  const bodyText = String(doc.body && doc.body.innerText || "");
  const summaryText = String((frame.previousElementSibling || {}).innerText || "");

  // The reflected property names, straight out of the constructor.
  const expected = ["id", "x", "y", "label", "closed"];
  const found = expected.filter((name) => new RegExp(`(^|\\s)${name}(\\s|$)`, "m").test(bodyText));

  const result = {
    summaryText: summaryText.slice(0, 160),
    bodyTextHead: bodyText.slice(0, 400),
    foundProperties: found,
    errors,
  };

  // The summary line names the type and counts its properties, rather than just saying "Trail".
  result.summaryNamesProperties = /Trail/.test(summaryText) && /5\s+propert/.test(summaryText);
  // Every constructor property reached the grid.
  result.allPropertiesRendered = found.length === expected.length;
  // The declared types are a column of their own, so this is the property table and not a
  // one-cell scalar fallback.
  result.rendersDeclaredTypes = /\bInt\b/.test(bodyText) && /\bDouble\b/.test(bodyText) && /\bBoolean\b/.test(bodyText);
  // And the values are the real ones, not a summary string. Whitespace is collapsed first: the
  // grid used to split a numeric cell into integer / dot / fraction spans for decimal alignment,
  // so `0.25` arrived in innerText as "0\n.\n25". The `textColumns` hint now keeps a property
  // column textual -- an `Int` property rendered as `7.00` before it -- but the flatten stays, so
  // this assertion cannot come back as a false red if a cell is ever split again.
  const flat = bodyText.replace(/\s+/g, "");
  result.rendersValues = /trail-7/.test(flat) && /0\.25/.test(flat) && /0\.75/.test(flat) &&
    /\btrue\b/.test(bodyText);
  // The decimal-alignment regression: an Int property must not be padded to the column's widest
  // fraction. `7.00` in the value column is the exact signature.
  result.intNotDecimalPadded = !/id7\.00/.test(flat);

  result.ok = result.summaryNamesProperties &&
    result.allPropertiesRendered &&
    result.rendersDeclaredTypes &&
    result.rendersValues &&
    result.intNotDecimalPadded &&
    result.errors.length === 0;
  if (!result.ok) {
    result.reason = !result.allPropertiesRendered
      ? `only ${found.length}/5 properties reached the grid: ${found}`
      : !result.rendersDeclaredTypes
        ? "no declared-type column, so this is not the property table"
        : !result.rendersValues
          ? "property values are missing or summarised"
          : !result.summaryNamesProperties
            ? `summary line does not count properties: ${result.summaryText}`
            : !result.intNotDecimalPadded
              ? "an Int property was decimal-padded to 7.00 by the numeric column aligner"
              : "unexpected h2 domain explorer content";
  }
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

# The keyframe browser's discovery failure, end to end in the real iframe.
#
# The names are the ones a live session actually produced: `a b c d d2 d3`, saved with
# `capture().save("d3".path)`, which writes an *extension-less* file because `saveKey` appends
# nothing. The old default glob asked for `**/*.json` and so matched none of them; the session then
# hand-typed `?` (four keys) and `??` (two), and nothing said that the second had dropped four the
# first had found. This snippet opens the browser at `??` on purpose, so the regression starts from
# the state that failed.
KEYFRAME_BROWSER_DISCOVERY_SNIPPET = """\
import afield.animation.keyframes.KeyframeScope
import afield.graphics.vulkan.buffers.Structure
import java.nio.file.Files

val dir = Files.createTempDirectory("ui-regression-keyframe-discovery")
val glow = Structure()
glow.bind("radius") { 4.0f }
val kfs = KeyframeScope()
kfs.target("glow@radius", glow)

listOf("a", "b", "c", "d", "d2", "d3").forEachIndexed { i, name ->
    glow.bind("radius") { 1f + i * 3f }
    // `glow@blur` is saved into every key and is NOT one of the scope's targets, so it is a value
    // that Apply would silently drop -- the mirror image of the "you have never saved this" row,
    // and the direction that had no marker.
    val key = kfs.capture()
    key["glow@blur"] = 2f + i
    key.save(dir.resolve(name), "look $name")
}
// The file macOS leaves in any folder a Finder window has opened. Not a key, and not a problem.
Files.writeString(dir.resolve(".DS_Store"), "Bud1 (this is not a key)")

keyframeBrowser(dir, pattern = "??", scope = kfs, width = 860, height = 380)
println("keyframe browser opened on " + dir)
"""

# Asserts the CELLS -- the key chips inside the iframe -- and not just that a browser appeared. The
# distinction matters here more than usual: the failure being pinned is a browser that renders
# perfectly while showing two of your six keys, so "the iframe exists" and "the panel is the right
# size" are both true in the broken state. The chip *names* are the only thing that separates them,
# and they are read as a set rather than by position, because a positional column check goes vacuous
# on a reorder.
#
# Then it clicks "show every key" and reads the chips again. That click is the one-action fix for the
# state the session ended in, so a regression that only checked the notice text would pass with a
# dead button.
KEYFRAME_BROWSER_DISCOVERY_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 12000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(100);
  }
  return predicate();
};
const chips = (doc) => [...doc.querySelectorAll(".kb-chip .kb-mono")]
  .map((node) => String(node.textContent || "").trim())
  .filter(Boolean)
  .sort();
try {
  const box = [...document.querySelectorAll(".box")]
    .find((candidate) => String(candidate.textContent || "").includes("KeyframeBrowserDiscoveryRegression"))
    || (window.selectedList && window.selectedList[0])
    || [...document.querySelectorAll(".box")].at(-1);
  if (!box) return { ok: false, reason: "box not found", errors };

  const outputArea = await waitFor(() => box.querySelector(".outputArea"), 8000);
  if (outputArea) {
    outputArea.style.visibility = "visible";
    outputArea.style.height = "auto";
  }

  const frame = await waitFor(() => box.querySelector("iframe.field-keyframe-browser"), 15000);
  if (!frame) return { ok: false, reason: "no keyframe browser iframe in the box output", errors };

  // Same origin, so the browser's own DOM is readable -- the only way to see which keys it drew.
  const doc = await waitFor(() => frame.contentDocument, 8000);
  if (!doc) return { ok: false, reason: "iframe document unreachable", errors };

  // The socket has to connect and the open reply has to land before there are any chips at all.
  await waitFor(() => chips(doc).length ? chips(doc) : null, 20000);

  const narrowChips = chips(doc);
  // Every notice card, joined -- NOT `querySelector(".kb-notice")`. There is more than one kind of
  // card now (discovery, and saved-slots-that-apply-to-nowhere), and a first-match read silently
  // starts answering about whichever one happens to render first. That is a positional check going
  // vacuous on a reorder, and it is how the first draft of this test failed.
  const notices = () => [...doc.querySelectorAll(".kb-notice")].map((n) => String(n.innerText || ""));
  const noticeText = notices().join(" | ");
  const problems = doc.querySelector(".kb-problems");
  const button = doc.querySelector("#kb-showall");

  const narrowNotices = notices();
  const result = { narrowChips, narrowNotices, noticeText: noticeText.slice(0, 300), errors };

  // 1. The narrow pattern really is narrow: two of six, and the two that `??` can match.
  result.narrowShowsTwo = narrowChips.length === 2 &&
    narrowChips.join(",") === "d2,d3";
  // 2. And it SAYS so. This line is the whole fix: silence here is what let four keys vanish.
  result.noticeCountsHiddenKeys = /4 more keys here are hidden by this pattern/.test(noticeText);
  // 3. The .DS_Store is counted as ignored, and nothing is red. A permanent false alarm in every
  //    directory a Finder window has opened is worse than no alarm at all.
  result.junkIsNotAnAlarm = /1 file ignored/.test(noticeText) && problems === null;
  // 4. The widen affordance exists.
  result.offersShowAll = !!button;

  if (button) {
    button.click();
    // Six is strictly more than two, so waiting for the count to grow is a real barrier rather
    // than a sleep.
    await waitFor(() => (chips(doc).length > narrowChips.length ? chips(doc) : null), 20000);
  }
  const wideChips = chips(doc);
  result.wideChips = wideChips;
  // 5. One click, every key -- read as a set, so a chip reorder cannot fake this.
  result.showAllRevealsEveryKey = wideChips.length === 6 &&
    wideChips.join(",") === "a,b,c,d,d2,d3";
  // 6. Floor, next to the number: six keys were saved, so fewer than six is the bug returning.
  result.atLeastSixKeys = wideChips.length >= 6;
  // 7. Nothing is hidden any more, so the hidden clause is gone from the notices. Read across ALL
  //    notice cards, not just the first: an orphan card now sits above the skip card, and checking
  //    only `querySelector` would have silently started reading the wrong one.
  result.wideNoticeText = notices().join(" | ").slice(0, 300);
  result.nothingHiddenOnceWidened = !/hidden by this pattern/.test(result.wideNoticeText);

  // 8. `glow@blur` is saved in all six keys and watched by no target, so Apply would drop it. The
  //    row used to render exactly like a live slot, with its real range, which is why the value of
  //    this assertion is that it names the slot rather than counting rows.
  result.orphanNoticed = /1 saved slot the live scope no longer watches/.test(result.wideNoticeText) &&
    /glow@blur/.test(result.wideNoticeText);
  const orphanNames = [...doc.querySelectorAll(".kb-name.kb-orphan")]
    .map((node) => String(node.textContent || "").trim()).sort();
  result.orphanNames = orphanNames;
  result.orphanRowMarked = orphanNames.length === 1 && orphanNames[0] === "glow@blur";
  // And the slot the scope DOES watch is not marked, so the marker is not simply on every row.
  const liveNames = [...doc.querySelectorAll(".kb-name")]
    .filter((node) => !node.classList.contains("kb-orphan"))
    .map((node) => String(node.textContent || "").trim());
  result.liveSlotNotMarked = liveNames.includes("glow@radius");
  // 9. Card order is a decision, not an accident: "you cannot see four of your keys" outranks "one
  //    slot you can see is unwired", and the top card is the one that gets read. Asserted at the
  //    narrow phase, where both cards are on screen at once.
  result.narrowNoticeOrder = narrowNotices.length === 2 &&
    /hidden by this pattern/.test(narrowNotices[0]) &&
    /no longer watches/.test(narrowNotices[1]);

  result.ok = result.narrowShowsTwo &&
    result.noticeCountsHiddenKeys &&
    result.junkIsNotAnAlarm &&
    result.offersShowAll &&
    result.showAllRevealsEveryKey &&
    result.atLeastSixKeys &&
    result.nothingHiddenOnceWidened &&
    result.orphanNoticed &&
    result.orphanRowMarked &&
    result.liveSlotNotMarked &&
    result.narrowNoticeOrder &&
    result.errors.length === 0;
  if (!result.ok) {
    result.reason = !result.narrowShowsTwo
      ? `pattern "??" drew ${narrowChips.length} chips (${narrowChips}), expected d2 and d3`
      : !result.noticeCountsHiddenKeys
        ? `the header does not say how many keys the pattern hid: "${result.noticeText}"`
        : !result.junkIsNotAnAlarm
          ? "a .DS_Store is still being reported as a problem rather than ignored"
          : !result.offersShowAll
            ? "no \"show every key\" button, so the hidden count cannot be acted on"
            : !result.showAllRevealsEveryKey
              ? `widening drew ${wideChips.length} chips (${wideChips}), expected all six`
              : !result.nothingHiddenOnceWidened
                ? `still claims keys are hidden after widening: "${result.wideNoticeText}"`
                : !result.orphanNoticed
                  ? `nothing says glow@blur applies to nowhere: "${result.wideNoticeText}"`
                  : !result.orphanRowMarked
                    ? `the struck-through rows were ${orphanNames}, expected just glow@blur`
                    : !result.liveSlotNotMarked
                      ? "glow@radius is watched by the scope and must not be marked orphaned"
                      : !result.narrowNoticeOrder
                        ? `notice cards are in the wrong order: ${result.narrowNotices}`
                        : "unexpected keyframe browser content";
  }
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""


TOAST_RESTACK_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 5000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(50);
  }
  return predicate();
};
const toasts = () => [...document.querySelectorAll(".field-toast")]
  .filter((node) => !node.classList.contains("field-toast-exit"));
const overlaps = (a, b) => a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top;
try {
  [...document.querySelectorAll(".bubble, .field-toast")].forEach((node) => node.remove());
  if (typeof window.notify !== "function") return { ok: false, reason: "notify missing", errors };
  const launcher = document.createElement("button");
  launcher.id = "ui-regression-guide-launcher";
  launcher.style.cssText = "position:fixed;left:10px;bottom:10px;width:130px;height:30px";
  const originalLauncher = document.getElementById("document-guide-launcher");
  const oldId = originalLauncher && originalLauncher.id;
  if (originalLauncher) originalLauncher.id = "ui-regression-original-launcher";
  launcher.id = "document-guide-launcher";
  document.body.appendChild(launcher);
  for (let i = 0; i < 5; i++) window.notify(`toast ${i}`, `toast-${i}`);
  await delay(350);
  // Newest first: toast 4 is leftmost, toast 1 rightmost (toast 0 overflowed).
  const live = toasts().sort((a, b) => a.getBoundingClientRect().left - b.getBoundingClientRect().left);
  const rects = live.map(node => node.getBoundingClientRect());
  const guide = launcher.getBoundingClientRect();
  const newestLeft = live.map(node => node.textContent).join() === "toast 4,toast 3,toast 2,toast 1";
  const horizontal = rects.length === 4 && newestLeft && rects.every(rect => Math.abs(rect.bottom - rects[0].bottom) < 2) &&
    rects.every((rect, i) => i === 0 || rect.left >= rects[i - 1].right + 3);
  const clearsGuide = rects.every(rect => !overlaps(rect, guide));
  const editor = document.createElement("div");
  editor.className = "monaco-editor-container";
  editor.style.cssText = `position:fixed;left:${rects[0].left}px;top:${rects[0].top}px;width:${rects[0].width}px;height:${rects[0].height}px;min-width:0`;
  document.body.appendChild(editor);
  const aboveToast = document.elementFromPoint(rects[0].left + 5, rects[0].top + 5) === editor;
  editor.remove();
  // Force a wrap without changing the browser window, then verify every toast remains visible.
  live.forEach(node => { node.style.width = `${Math.max(100, window.innerWidth * 0.45)}px`; node.style.maxWidth = "none"; });
  window.restackNotifyBubbles();
  const wrapped = live.map(node => node.getBoundingClientRect());
  const wrapOk = wrapped.some(rect => rect.bottom < wrapped[0].bottom - 2) &&
    wrapped.every((rect, i) => rect.left >= 0 && rect.right <= window.innerWidth && !overlaps(rect, guide) &&
      wrapped.every((other, j) => i === j || !overlaps(rect, other)));
  live.forEach(node => { node.style.width = ""; node.style.maxWidth = ""; });
  launcher.remove();
  if (originalLauncher) originalLauncher.id = oldId;
  window.restackNotifyBubbles();
  await delay(100);
  const result = { count: live.length, newestLeft, horizontal, clearsGuide, aboveToast, wrapOk, errors };
  result.ok = horizontal && clearsGuide && aboveToast && wrapOk && errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

COMMAND_PALETTE_SMOKE_SWEEP_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);

const paletteVisible = () => {
  const palette = document.querySelector(".afield-palette");
  return palette ? getComputedStyle(palette).display !== "none" : false;
};
const boxUid = (box) => box && (box.uid || box.getAttribute("uid") || box.getAttribute("data-uid") || "");
const boxes = () => [...document.querySelectorAll(".box")];
const waitFor = async (predicate, timeoutMs = 3000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(50);
  }
  return predicate();
};

async function runPaletteCommand(query, options) {
  window.openFieldCommandPalette(options || {});
  await delay(250);
  const input = document.querySelector(".afield-palette-input");
  if (!input) return { ok: false, query, reason: "palette input missing" };
  input.value = query;
  input.dispatchEvent(new Event("input", { bubbles: true }));
  await delay(300);
  const rows = [...document.querySelectorAll(".afield-palette-row")].map(row => row.textContent.trim());
  input.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true, cancelable: true }));
  await delay(400);
  return { ok: true, query, rows: rows.slice(0, 5), paletteVisible: paletteVisible() };
}

try {
  const ed = window.globalEditor;
  if (!ed) return { ok: false, reason: "globalEditor missing", errors };
  if (typeof window.openFieldCommandPalette !== "function") return { ok: false, reason: "openFieldCommandPalette missing", errors };

  const initialBoxes = boxes();
  const seed = (window.selectedList && window.selectedList[0]) || initialBoxes.at(-1);
  if (seed && typeof window.selectBox === "function") window.selectBox(seed);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();
  ed.focus();

  const beforeNewBoxCount = boxes().length;
  const documentCommand = await runPaletteCommand("new box", { includeEditor: false, editor: ed });
  const afterNewBoxCount = await waitFor(() => boxes().length > beforeNewBoxCount ? boxes().length : 0);

  const target = seed || boxes().at(-1);
  const targetUid = boxUid(target);
  if (target && typeof window.selectBox === "function") window.selectBox(target);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();
  await delay(250);

  const propertyCommand = await runPaletteCommand("switch to metadata", { includeEditor: false, editor: ed });
  await waitFor(() => (window.selectedProperty || window.currentSelectedProperty) === "metadata", 3000);
  const selectedProperty = window.selectedProperty || window.currentSelectedProperty || "";

  window.__uiRegressionSmokeActionRan = false;
  window.__uiRegressionSmokeActionThis = null;
  ed.addAction({
    id: "ui-regression-smoke-action",
    label: "UI Regression Smoke Action",
    run: function(editorArg) {
      window.__uiRegressionSmokeActionRan = editorArg === ed;
      window.__uiRegressionSmokeActionThis = this && this.id;
      ed.focus();
    },
  });
  const editorCommand = await runPaletteCommand("ui regression smoke action", { includeEditor: true, editor: ed });

  const result = {
    beforeNewBoxCount,
    afterNewBoxCount,
    targetUid,
    selectedProperty,
    actionRan: !!window.__uiRegressionSmokeActionRan,
    actionThis: window.__uiRegressionSmokeActionThis,
    editorFocus: ed.hasTextFocus(),
    documentCommand,
    propertyCommand,
    editorCommand,
    paletteVisible: paletteVisible(),
    errors,
  };
  result.ok = result.afterNewBoxCount > result.beforeNewBoxCount &&
    result.selectedProperty === "metadata" &&
    result.actionRan &&
    result.actionThis === "ui-regression-smoke-action" &&
    result.editorFocus === true &&
    result.paletteVisible === false &&
    result.documentCommand.paletteVisible === false &&
    result.propertyCommand.paletteVisible === false &&
    result.editorCommand.paletteVisible === false &&
    result.errors.length === 0;
  if (result.ok) {
    window.openFieldCommandPalette({ includeEditor: true, editor: ed });
    await delay(150);
    const captureInput = document.querySelector(".afield-palette-input");
    if (captureInput) {
      captureInput.value = "ui regression smoke action";
      captureInput.dispatchEvent(new Event("input", { bubbles: true }));
      await delay(200);
    }
    result.capturePaletteVisible = !!captureInput && paletteVisible();
    result.ok = result.ok && result.capturePaletteVisible;
  }
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

EDITOR_OPEN_EDIT_SYNC_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 5000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(75);
  }
  return predicate();
};
const normalize = (value) => String(value || "").replace(/\r\n/g, "\n");
try {
  const ed = window.globalEditor;
  const selected = window.currentSelectedCode && window.currentSelectedCode[0] ? window.currentSelectedCode[0] : null;
  const uid = selected && (selected.uid || selected.getAttribute?.("uid")) || "";
  if (!ed) return { ok: false, reason: "globalEditor missing", errors };
  if (!selected || !uid) return { ok: false, reason: "selected box missing", errors };
  if (typeof window.switchToProperty !== "function") return { ok: false, reason: "switchToProperty missing", uid, errors };

  const codeText = "val uiRegressionEditorSync = 42\nprintln(\"editor-sync \" + uiRegressionEditorSync)\n";
  const metadataText = "title: editor sync regression\nkind: ui-regression\n";

  ed.focus();
  ed.setValue(codeText);
  const codeSynced = await waitFor(() => normalize(selected.code) === codeText ? true : false);

  window.switchToProperty(uid, "metadata");
  const metadataOpen = await waitFor(() =>
    (window.selectedProperty === "metadata" || window.currentSelectedProperty === "metadata") &&
    normalize(ed.getModel().getValue()) === normalize(selected.metadata || "")
  );

  ed.setValue(metadataText);
  const metadataSynced = await waitFor(() => normalize(selected.metadata) === metadataText ? true : false);

  window.switchToProperty(uid, "code");
  const codeReopened = await waitFor(() =>
    (window.selectedProperty === "code" || window.currentSelectedProperty === "code") &&
    normalize(ed.getModel().getValue()) === codeText
  );

  const result = {
    uid,
    codeSynced: !!codeSynced,
    metadataOpen: !!metadataOpen,
    metadataSynced: !!metadataSynced,
    codeReopened: !!codeReopened,
    selectedProperty: window.selectedProperty || "",
    currentSelectedProperty: window.currentSelectedProperty || "",
    modelValue: normalize(ed.getModel().getValue()),
    selectedCode: normalize(selected.code),
    selectedMetadata: normalize(selected.metadata),
    editorFocus: ed.hasTextFocus(),
    errors,
  };
  result.ok = result.codeSynced &&
    result.metadataOpen &&
    result.metadataSynced &&
    result.codeReopened &&
    result.modelValue === codeText &&
    result.selectedCode === codeText &&
    result.selectedMetadata === metadataText &&
    result.editorFocus === true &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

INSERT_STACK_MARKER_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const ed = window.globalEditor;
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
try {
  if (!ed) return { ok: false, reason: "globalEditor missing", errors };
  ed.setValue("println(1)");
  ed.setPosition({ lineNumber: 1, column: 1 });
  ed.focus();
  const before = ed.getModel().getValue();
  window.openFieldCommandPalette({ includeEditor: true, editor: ed });
  await delay(250);
  const input = document.querySelector(".afield-palette-input");
  if (!input) return { ok: false, reason: "palette input missing", before, errors };
  input.value = "insert stack mark";
  input.dispatchEvent(new Event("input", { bubbles: true }));
  await delay(250);
  const rows = [...document.querySelectorAll(".afield-palette-row")].map(row => row.textContent.trim());
  input.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true, cancelable: true }));
  await delay(250);
  const after = ed.getModel().getValue();
  const palette = document.querySelector(".afield-palette");
  const result = {
    rows: rows.slice(0, 5),
    before,
    after,
    changed: before !== after,
    inserted: /__m\("[A-Za-z0-9+\/-]+"\)/.test(after),
    focus: ed.hasTextFocus(),
    paletteVisible: palette ? getComputedStyle(palette).display !== "none" : null,
    errors,
  };
  result.ok = result.changed &&
    result.inserted &&
    result.focus === true &&
    result.paletteVisible === false &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

CONTROLLERS_EDITABLE_LINES_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
try {
  const boxes = [...document.querySelectorAll(".box")];
  const selected = window.selectedList && window.selectedList[0] ? window.selectedList[0] : null;
  const box = selected || boxes.find((candidate) => String(candidate.textContent || "").includes("EditableLinesRegression")) || boxes.at(-1) || null;
  const uid = box ? (box.uid || box.getAttribute("uid") || box.getAttribute("data-uid") || "") : "";
  const result = { uid, fieldHref: window.location.href, boxCount: boxes.length };
  if (!box || !uid) return { ok: false, reason: "box not found", ...result, errors };

  if (typeof window.selectBox === "function") window.selectBox(box);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();
  await delay(700);

  const url = new URL(window.location.href);
  const documentName = url.searchParams.get("file") || "scratch";
  const panel = document.createElement("div");
  panel.id = "__ui_regression_controller_preview";
  panel.style.cssText = [
    "position:fixed",
    "right:24px",
    "top:24px",
    "width:min(520px,46vw)",
    "height:min(900px,88vh)",
    "z-index:2147483000",
    "background:#0b0d0f",
    "border:1px solid rgba(255,255,255,0.28)",
    "box-shadow:0 18px 50px rgba(0,0,0,0.42)",
    "overflow:hidden"
  ].join(";");
  const iframe = document.createElement("iframe");
  iframe.id = "__ui_regression_controller_iframe";
  iframe.src = `/controllers?page=outputs&file=${encodeURIComponent(documentName)}`;
  iframe.style.cssText = "width:100%;height:100%;border:0;display:block;background:#050505;";
  panel.replaceChildren(iframe);
  document.getElementById("__ui_regression_controller_preview")?.remove();
  document.body.appendChild(panel);

  await new Promise((resolve) => {
    iframe.addEventListener("load", resolve, { once: true });
    setTimeout(resolve, 5000);
  });

  const deadline = Date.now() + 12000;
  let last = {};
  while (Date.now() < deadline) {
    const doc = iframe.contentDocument;
    const state = doc?.querySelector("#outputs-state")?.textContent || "";
    const frames = doc ? [...doc.querySelectorAll("#outputs-list iframe")] : [];
    const frame = frames[0] || null;
    const outputDoc = frame && frame.contentDocument;
    const editor = outputDoc && outputDoc.querySelector("[data-field-fline-editor=\"true\"]");
    const svg = outputDoc && outputDoc.querySelector(".field-fline-editor-canvas");
    last = {
      ...result,
      controllerHref: iframe.contentWindow ? iframe.contentWindow.location.href : iframe.src,
      state,
      frameCount: frames.length,
      frameKind: frame && frame.dataset ? frame.dataset.outputKind || "" : "",
      frameHeight: frame ? Math.round(frame.getBoundingClientRect().height) : 0,
      frameAspect: frame && frame.dataset ? frame.dataset.flineEditorAspect || "" : "",
      hasEditor: !!editor,
      initialized: !!(editor && editor.__fieldFLineEditorInitialized),
      svgChildren: svg ? svg.childElementCount : 0,
      svgWidth: svg ? Math.round(svg.getBoundingClientRect().width) : 0,
      svgHeight: svg ? Math.round(svg.getBoundingClientRect().height) : 0,
      bodyClass: outputDoc && outputDoc.body ? outputDoc.body.className : "",
      errors: [
        ...errors,
        ...(doc ? [...doc.querySelectorAll(".error, .field-error")].map(e => e.textContent).slice(0, 5) : [])
      ],
    };
    last.ok = String(last.state).includes("EditableLinesRegression") &&
      last.frameCount === 1 &&
      last.frameKind === "fline-editor" &&
      last.hasEditor &&
      last.initialized &&
      last.svgChildren > 0 &&
      last.svgWidth > 0 &&
      last.svgHeight > 0 &&
      last.errors.length === 0;
    if (last.ok) return last;
    await delay(250);
  }
  return { ok: false, reason: "controllers editable lines output did not become ready", ...last };
} finally {
  window.removeEventListener("error", onError);
}
"""

CONTROLLERS_STATIC_LINES_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
try {
  const boxes = [...document.querySelectorAll(".box")];
  const selected = window.selectedList && window.selectedList[0] ? window.selectedList[0] : null;
  const box = selected || boxes.find((candidate) => String(candidate.textContent || "").includes("StaticLinesRegression")) || boxes.at(-1) || null;
  const uid = box ? (box.uid || box.getAttribute("uid") || box.getAttribute("data-uid") || "") : "";
  const result = { uid, fieldHref: window.location.href, boxCount: boxes.length };
  if (!box || !uid) return { ok: false, reason: "box not found", ...result, errors };

  if (typeof window.selectBox === "function") window.selectBox(box);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();
  await delay(700);

  const url = new URL(window.location.href);
  const documentName = url.searchParams.get("file") || "scratch";
  const panel = document.createElement("div");
  panel.id = "__ui_regression_static_lines_preview";
  panel.style.cssText = [
    "position:fixed",
    "right:24px",
    "top:24px",
    "width:min(520px,46vw)",
    "height:min(900px,88vh)",
    "z-index:2147483000",
    "background:#0b0d0f",
    "border:1px solid rgba(255,255,255,0.28)",
    "box-shadow:0 18px 50px rgba(0,0,0,0.42)",
    "overflow:hidden"
  ].join(";");
  const iframe = document.createElement("iframe");
  iframe.id = "__ui_regression_static_lines_iframe";
  iframe.src = `/controllers?page=outputs&file=${encodeURIComponent(documentName)}`;
  iframe.style.cssText = "width:100%;height:100%;border:0;display:block;background:#050505;";
  panel.replaceChildren(iframe);
  document.getElementById("__ui_regression_static_lines_preview")?.remove();
  document.body.appendChild(panel);

  await new Promise((resolve) => {
    iframe.addEventListener("load", resolve, { once: true });
    setTimeout(resolve, 5000);
  });

  const deadline = Date.now() + 12000;
  let last = {};
  while (Date.now() < deadline) {
    const doc = iframe.contentDocument;
    const state = doc?.querySelector("#outputs-state")?.textContent || "";
    const frames = doc ? [...doc.querySelectorAll("#outputs-list iframe")] : [];
    const frame = frames[0] || null;
    const outputDoc = frame && frame.contentDocument;
    const lines = outputDoc && outputDoc.querySelector(".afield-lines-output");
    const svg = outputDoc && outputDoc.querySelector(".afield-lines-output svg");
    last = {
      ...result,
      controllerHref: iframe.contentWindow ? iframe.contentWindow.location.href : iframe.src,
      state,
      frameCount: frames.length,
      frameKind: frame && frame.dataset ? frame.dataset.outputKind || "" : "",
      frameHeight: frame ? Math.round(frame.getBoundingClientRect().height) : 0,
      hasLines: !!lines,
      linesInitialized: !!(lines && lines.__fieldControllerLinesState),
      svgChildren: svg ? svg.childElementCount : 0,
      svgViewBox: svg ? svg.getAttribute("viewBox") || "" : "",
      svgWidth: svg ? Math.round(svg.getBoundingClientRect().width) : 0,
      svgHeight: svg ? Math.round(svg.getBoundingClientRect().height) : 0,
      errors: [
        ...errors,
        ...(doc ? [...doc.querySelectorAll(".error, .field-error")].map(e => e.textContent).slice(0, 5) : [])
      ],
    };
    last.ok = String(last.state).includes("StaticLinesRegression") &&
      last.frameCount === 1 &&
      last.frameKind !== "fline-editor" &&
      last.hasLines &&
      last.linesInitialized &&
      last.svgChildren > 0 &&
      last.svgWidth > 0 &&
      last.svgHeight > 0 &&
      last.errors.length === 0;
    if (last.ok) return last;
    await delay(250);
  }
  return { ok: false, reason: "controllers static lines output did not become ready", ...last };
} finally {
  window.removeEventListener("error", onError);
}
"""

CONTROLLERS_CONTROL_GROUP_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
try {
  const boxes = [...document.querySelectorAll(".box")];
  const selected = window.selectedList && window.selectedList[0] ? window.selectedList[0] : null;
  const box = selected || boxes.find((candidate) => String(candidate.textContent || "").includes("ControllerControlsRegression")) || boxes.at(-1) || null;
  const uid = box ? (box.uid || box.getAttribute("uid") || box.getAttribute("data-uid") || "") : "";
  const result = { uid, fieldHref: window.location.href, boxCount: boxes.length };
  if (!box || !uid) return { ok: false, reason: "box not found", ...result, errors };

  if (typeof window.selectBox === "function") window.selectBox(box);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();
  await delay(900);

  const url = new URL(window.location.href);
  const documentName = url.searchParams.get("file") || "scratch";
  const panel = document.createElement("div");
  panel.id = "__ui_regression_controller_controls_preview";
  panel.style.cssText = [
    "position:fixed",
    "right:24px",
    "top:24px",
    "width:min(920px,70vw)",
    "height:min(900px,88vh)",
    "z-index:2147483000",
    "background:#0b0d0f",
    "border:1px solid rgba(255,255,255,0.28)",
    "box-shadow:0 18px 50px rgba(0,0,0,0.42)",
    "display:grid",
    "grid-template-columns:1fr 1fr",
    "gap:1px",
    "overflow:hidden"
  ].join(";");
  const controlsFrame = document.createElement("iframe");
  controlsFrame.id = "__ui_regression_controls_iframe";
  controlsFrame.src = `/controllers?page=controls&file=${encodeURIComponent(documentName)}`;
  controlsFrame.style.cssText = "width:100%;height:100%;border:0;display:block;background:#050505;";
  const outputsFrame = document.createElement("iframe");
  outputsFrame.id = "__ui_regression_controls_outputs_iframe";
  outputsFrame.src = `/controllers?page=outputs&file=${encodeURIComponent(documentName)}`;
  outputsFrame.style.cssText = "width:100%;height:100%;border:0;display:block;background:#050505;";
  panel.replaceChildren(controlsFrame, outputsFrame);
  document.getElementById("__ui_regression_controller_controls_preview")?.remove();
  document.body.appendChild(panel);

  await Promise.all([controlsFrame, outputsFrame].map((frame) => new Promise((resolve) => {
    frame.addEventListener("load", resolve, { once: true });
    setTimeout(resolve, 5000);
  })));

  const expectedLabels = ["gain", "enabled", "label", "velocity", "tint"];
  const controlTypesReady = (doc, rootSelector) => {
    const root = doc && doc.querySelector(rootSelector);
    const controls = root ? [...root.querySelectorAll(".phone-control")] : [];
    const labels = controls.map((node) => node.querySelector(".phone-control-label")?.textContent?.trim() || "");
    return {
      count: controls.length,
      labels,
      hasSlider: !!root?.querySelector(".phone-control-slider input[type='range']"),
      sliderValue: root?.querySelector(".phone-control-slider .phone-control-value")?.textContent || "",
      sliderTransform: root?.querySelector(".phone-control-slider .phone-control-value") ? doc.defaultView.getComputedStyle(root.querySelector(".phone-control-slider .phone-control-value")).textTransform : "",
      hasCheckbox: !!root?.querySelector(".phone-control-checkbox .phone-toggle"),
      hasString: !!root?.querySelector(".phone-control-string .phone-text-input"),
      hasVec2: !!root?.querySelector(".phone-control-vec2 .phone-vec2-pad"),
      hasColor: !!root?.querySelector(".phone-control-color .phone-color-input"),
    };
  };

  const deadline = Date.now() + 12000;
  let last = {};
  while (Date.now() < deadline) {
    const controlsDoc = controlsFrame.contentDocument;
    const outputsDoc = outputsFrame.contentDocument;
    const controlsState = controlsDoc?.querySelector("#group-state")?.textContent || "";
    const outputsState = outputsDoc?.querySelector("#outputs-state")?.textContent || "";
    const controls = controlTypesReady(controlsDoc, "#group-controls");
    const outputControls = controlTypesReady(outputsDoc, "#outputs-controls");
    const outputFrames = outputsDoc ? [...outputsDoc.querySelectorAll("#outputs-list iframe")] : [];
    const summaryFrame = outputFrames[0] || null;
    const summaryDoc = summaryFrame && summaryFrame.contentDocument;
    const summary = summaryDoc?.querySelector("#controllers-control-summary");
    last = {
      ...result,
      controlsState,
      outputsState,
      controls,
      outputControls,
      outputFrameCount: outputFrames.length,
      hasSummary: !!summary,
      summaryText: summary ? summary.textContent.trim() : "",
      errors: [
        ...errors,
        ...(controlsDoc ? [...controlsDoc.querySelectorAll(".error, .field-error")].map(e => e.textContent).slice(0, 5) : []),
        ...(outputsDoc ? [...outputsDoc.querySelectorAll(".error, .field-error")].map(e => e.textContent).slice(0, 5) : [])
      ],
    };
    const controlsReady = controls.count === 5 &&
      expectedLabels.every((label) => controls.labels.includes(label)) &&
      controls.hasSlider && controls.sliderValue.endsWith(" m/s²") && controls.sliderTransform === "none" && controls.hasCheckbox && controls.hasString && controls.hasVec2 && controls.hasColor;
    const outputsReady = outputControls.count === 5 &&
      expectedLabels.every((label) => outputControls.labels.includes(label)) &&
      outputControls.hasSlider && outputControls.sliderValue.endsWith(" m/s²") && outputControls.sliderTransform === "none" && outputControls.hasCheckbox && outputControls.hasString && outputControls.hasVec2 && outputControls.hasColor &&
      last.outputFrameCount === 1 &&
      last.hasSummary &&
      last.summaryText.includes("native controller controls ready");
    last.ok = String(controlsState).includes("ControllerControlsRegression") &&
      String(outputsState).includes("ControllerControlsRegression") &&
      controlsReady &&
      outputsReady &&
      last.errors.length === 0;
    if (last.ok) {
      const slider = controlsDoc.querySelector("#group-controls .phone-control-slider input[type='range']");
      slider.value = "0.63";
      slider.dispatchEvent(new controlsFrame.contentWindow.Event("input", { bubbles: true }));
      last.sliderAfterInput = controlsDoc.querySelector("#group-controls .phone-control-slider .phone-control-value")?.textContent || "";
      last.ok = last.sliderAfterInput === "0.63 m/s²";
      return last;
    }
    await delay(250);
  }
  return { ok: false, reason: "controller native control group did not become ready", ...last };
} finally {
  window.removeEventListener("error", onError);
}
"""

CONTROLLERS_MOBILE_WORKSPACE_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const waitFor = async (predicate, timeoutMs = 20000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(100);
  }
  return predicate();
};
const boxes = [...document.querySelectorAll(".box")];
const box = (window.selectedList && window.selectedList[0]) || boxes.find(node => String(node.textContent || "").includes("MobileControllerRegression")) || boxes.at(-1);
const uid = box && (box.uid || box.getAttribute("uid") || box.getAttribute("data-uid") || "");
if (!uid) return { ok: false, reason: "selected mobile controller box missing" };

const url = new URL(window.location.href);
const documentName = url.searchParams.get("file") || "scratch";
const controllerQuery = new URLSearchParams({ page: "select", file: documentName });
if (url.searchParams.get("scratch")) controllerQuery.set("scratch", url.searchParams.get("scratch"));
if (url.searchParams.get("sessionKey")) controllerQuery.set("sessionKey", url.searchParams.get("sessionKey"));
document.getElementById("__ui_regression_mobile_controller")?.remove();
const frame = document.createElement("iframe");
frame.id = "__ui_regression_mobile_controller";
frame.src = `/controllers?${controllerQuery.toString()}`;
frame.style.cssText = [
  "position:fixed", "left:18px", "top:18px", "width:390px", "height:844px",
  "z-index:2147483000", "border:0", "outline:1px solid rgba(72,201,255,.8)", "background:#050505",
  "box-shadow:0 18px 60px rgba(0,0,0,.72)"
].join(";");
document.body.appendChild(frame);
await new Promise(resolve => { frame.addEventListener("load", resolve, { once: true }); setTimeout(resolve, 5000); });

const controllerDoc = frame.contentDocument;
const controllerWin = frame.contentWindow;
const workspace = await waitFor(() => controllerDoc?.querySelector(".workspace-frame"));
const workspaceWin = workspace && workspace.contentWindow;
const palette = await waitFor(() => workspaceWin?.document?.querySelector(".afield-palette"));
const paletteInput = palette?.querySelector(".afield-palette-input");
const selectedUid = workspaceWin?.selectedList?.[0]?.uid || "";
paletteInput?.focus();
if (typeof workspaceWin?.selectionContextChanged === "function") workspaceWin.selectionContextChanged();
await delay(400);
const selectPageStayedOpen = controllerDoc?.querySelector('[data-controller-page="select"]')?.classList.contains("active") === true;
const paletteStayedOpen = !!palette && workspaceWin.getComputedStyle(palette).display !== "none";
paletteInput.value = "MobileControllerRegression";
paletteInput.dispatchEvent(new Event("input", { bubbles: true }));
const paletteInputAcceptedText = paletteInput.value === "MobileControllerRegression";
const phone390 = {
  width: controllerDoc?.documentElement.clientWidth || 0,
  height: controllerDoc?.documentElement.clientHeight || 0,
  tabs: controllerDoc?.querySelectorAll(".controller-tab").length || 0,
  paletteVisible: !!palette && workspaceWin.getComputedStyle(palette).display !== "none",
  paletteInputFont: paletteInput ? parseFloat(workspaceWin.getComputedStyle(paletteInput).fontSize) : 0,
  selectedUid,
  selectPageStayedOpen,
  paletteStayedOpen,
  paletteInputAcceptedText,
};

const resultRow = await waitFor(() => [...palette.querySelectorAll(".afield-palette-row")]
  .find(row => String(row.textContent || "").includes("MobileControllerRegression")));
resultRow?.click();
const selectionResultActivatedEditor = await waitFor(() =>
  controllerDoc?.querySelector('[data-page="editor"]')?.classList.contains("active") === true &&
  workspaceWin.getComputedStyle(palette).display === "none");
const workspaceAfterSelection = controllerDoc?.querySelector("#select-frame-host .workspace-frame");
const workspaceFramePreserved = workspaceAfterSelection === workspace && workspaceAfterSelection?.contentWindow === workspaceWin;
const selectedResultSettled = await waitFor(() => workspaceWin?.selectedList?.[0]?.uid === uid);
const editorModel = await waitFor(() => {
  const model = workspaceWin?.globalEditor?.getModel?.();
  return model?.getValue?.().includes("mobile controller editor") ? model : null;
});
const editorValue = editorModel?.getValue?.() || "";
const editorVisible = !!workspaceWin?.document?.querySelector(".monaco-editor");

controllerDoc?.querySelector('[data-page="chat"]')?.click();
const chatFrame = await waitFor(() => controllerDoc?.querySelector("#chat-frame-host .remote-frame"));
const chatWin = chatFrame && chatFrame.contentWindow;
const chatRoot = await waitFor(() => chatWin?.document?.querySelector("#controller-chat-root"));
const chatReady = await waitFor(() => {
  const heading = chatRoot?.querySelector(".controller-chat-heading")?.textContent || "";
  const container = chatRoot?.querySelector(".controller-chat-container");
  return heading.includes("MobileControllerRegression") && container && typeof chatWin?.aiChatUpdate === "function" ? container : null;
});
const chatContainer = chatReady || chatRoot?.querySelector(".controller-chat-container");
const fixtureHistory = [
  "<<you>>", "Please update the shader on this box.",
  "<<progress>>", "Using EditFileRequest", '{"file":"fragment","newContentChars":312,"newContentPreview":"#version 450"}',
  "<<progress>>", "CompileKotlin finished", "success=true diagnostics=0",
  "<<ai>>", "Updated `fragment` and verified the change."
].join("\n");
if (chatWin?.aiChatUpdate && chatContainer) chatWin.aiChatUpdate(chatContainer, uid, fixtureHistory);
const editSummary = await waitFor(() => chatRoot?.querySelector('.ai-chat-progress[data-kind="edit"]'));
const chatTextarea = await waitFor(() => chatRoot?.querySelector(".ai-chat-input textarea"));
const sendButton = chatRoot?.querySelector(".ai-chat-input button");

frame.style.width = "430px";
frame.style.height = "932px";
await delay(150);
const phone430 = {
  width: controllerDoc?.documentElement.clientWidth || 0,
  height: controllerDoc?.documentElement.clientHeight || 0,
  navBottom: Math.round(controllerDoc?.querySelector(".page-tabs")?.getBoundingClientRect().bottom || 0),
};

frame.style.width = "390px";
frame.style.height = "430px";
await delay(180);
chatTextarea?.focus();
const inputRect = chatTextarea?.getBoundingClientRect();
const navRect = controllerDoc?.querySelector(".page-tabs")?.getBoundingClientRect();
const compact = {
  width: controllerDoc?.documentElement.clientWidth || 0,
  height: controllerDoc?.documentElement.clientHeight || 0,
  navVisible: !!navRect && navRect.bottom <= 431 && navRect.top >= 0,
  inputVisible: !!inputRect && inputRect.bottom <= (chatWin?.innerHeight || 0) + 1 && inputRect.top >= 0,
};

frame.style.width = "390px";
frame.style.height = "844px";
await delay(180);

const result = {
  uid,
  phone390,
  phone430,
  compact,
  selectionResultActivatedEditor: !!selectionResultActivatedEditor,
  workspaceFramePreserved,
  selectedResultSettled: !!selectedResultSettled,
  editorVisible,
  editorHasFixture: editorValue.includes("mobile controller editor"),
  chatHeading: chatRoot?.querySelector(".controller-chat-heading")?.textContent || "",
  chatHasInput: !!chatTextarea,
  chatHasSend: !!sendButton && chatWin.getComputedStyle(sendButton).display !== "none",
  editSummary: editSummary?.querySelector("summary")?.textContent?.trim() || "",
  editOpen: !!editSummary?.open,
};
result.ok = phone390.width === 390 && phone390.height === 844 && phone390.tabs === 6 &&
  phone390.paletteVisible && phone390.paletteInputFont >= 16 && phone390.selectedUid === uid &&
  phone390.selectPageStayedOpen && phone390.paletteStayedOpen && phone390.paletteInputAcceptedText &&
  result.selectionResultActivatedEditor && result.workspaceFramePreserved && result.selectedResultSettled &&
  phone430.width === 430 && phone430.height === 932 && phone430.navBottom === 932 &&
  compact.width === 390 && compact.height === 430 && compact.navVisible && compact.inputVisible &&
  result.editorVisible && result.editorHasFixture && result.chatHasInput && result.chatHasSend &&
  result.chatHeading.includes("MobileControllerRegression") && result.editSummary.includes("fragment") && result.editOpen;
return result.ok ? result : { ok: false, reason: "mobile controller workspace did not satisfy phone layout contract", ...result };
"""

SELECTION_SCREENSHOT_BACKDOOR_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 6000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(75);
  }
  return predicate();
};
try {
  const ed = window.globalEditor;
  const boxes = [...document.querySelectorAll(".box")];
  const source = boxes.find((candidate) => String(candidate.textContent || "").includes("ScreenshotBackdoorSource")) || null;
  const target = boxes.find((candidate) => String(candidate.textContent || "").includes("ScreenshotBackdoorTarget")) ||
    (window.selectedList && window.selectedList[0]) ||
    boxes.at(-1) ||
    null;
  const sourceUid = source ? (source.uid || source.getAttribute("uid") || source.getAttribute("data-uid") || "") : "";
  const targetUid = target ? (target.uid || target.getAttribute("uid") || target.getAttribute("data-uid") || "") : "";
  if (!ed) return { ok: false, reason: "globalEditor missing", errors };
  if (!source || !target || !targetUid) return { ok: false, reason: "test boxes missing", sourceUid, targetUid, boxCount: boxes.length, errors };

  if (typeof window.selectBox === "function") window.selectBox(target);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();
  if (typeof window.switchToProperty === "function") window.switchToProperty(targetUid, "code");
  await waitFor(() => window.currentSelectedCode && window.currentSelectedCode[0] === target, 3000);
  await waitFor(() => ed.getModel() && String(ed.getModel().getValue()).includes("selection screenshot target"), 3000);
  ed.focus();
  await delay(250);

  const selectedList = window.selectedList ? [...window.selectedList] : [];
  const currentSelectedCode = window.currentSelectedCode ? [...window.currentSelectedCode] : [];
  const targetRect = target.getBoundingClientRect();
  const sourceSelected = selectedList.includes(source) || currentSelectedCode.includes(source);
  const targetSelected = selectedList.includes(target) || currentSelectedCode.includes(target);
  const modelValue = ed.getModel() ? ed.getModel().getValue() : "";
  const output = target.querySelector("#selection-screenshot-output");
  const result = {
    sourceUid,
    targetUid,
    selectedCount: selectedList.length,
    currentSelectedCodeCount: currentSelectedCode.length,
    sourceSelected,
    targetSelected,
    selectedProperty: window.selectedProperty || window.currentSelectedProperty || "",
    editorHasTargetCode: modelValue.includes("selection screenshot target"),
    editorFocus: ed.hasTextFocus(),
    targetWidth: Math.round(targetRect.width || 0),
    targetHeight: Math.round(targetRect.height || 0),
    hasOutput: !!output,
    errors,
  };
  result.ok = result.sourceUid &&
    result.targetUid &&
    result.sourceUid !== result.targetUid &&
    result.targetSelected &&
    !result.sourceSelected &&
    result.selectedProperty === "code" &&
    result.editorHasTargetCode &&
    result.editorFocus &&
    result.targetWidth > 0 &&
    result.targetHeight > 0 &&
    result.hasOutput &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

SELECTION_SUBTITLE_BOX_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 3000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(75);
  }
  return predicate();
};
try {
  const target =
    [...document.querySelectorAll(".box")].find((candidate) => String(candidate.textContent || "").includes("SelectionSubtitleRegression")) ||
    (window.selectedList && window.selectedList[0]) ||
    null;
  if (!target) return { ok: false, reason: "test box missing", boxCount: document.querySelectorAll(".box").length, errors };

  if (typeof window.selectBox === "function") window.selectBox(target);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();

  const pathText = await waitFor(() => target.querySelector(".file-proxy-path")?.textContent?.trim() || "", 3000);
  const selectedBefore = getComputedStyle(target, "::before");
  const beforeBorderWidthPx = Number.parseFloat(selectedBefore.borderTopWidth || selectedBefore.borderWidth || "0") || 0;
  const boxStyle = getComputedStyle(target);
  const head = target.querySelector(".file-proxy-path-head");
  const tail = target.querySelector(".file-proxy-path-tail");
  const result = {
    selected: target.classList.contains("selected"),
    fileProxyBox: target.classList.contains("file-proxy-box"),
    pathText,
    tailText: tail?.textContent || "",
    headTruncated: !!head && head.scrollWidth > head.clientWidth,
    tailWhole: !!tail && tail.clientWidth > 0 && tail.scrollWidth <= tail.clientWidth,
    beforeBorderColor: selectedBefore.borderColor,
    beforeBorderWidth: selectedBefore.borderWidth,
    beforeBorderWidthPx,
    beforeIsSelectedColor: /72,\s*201,\s*255/.test(selectedBefore.borderColor),
    boxBorderColor: boxStyle.borderColor,
    boxIsSelectedColor: /72,\s*201,\s*255/.test(boxStyle.borderColor),
    errors,
  };
  result.ok = result.selected &&
    result.fileProxyBox &&
    !!result.pathText &&
    result.tailText === "/scenes/regression.txt" &&
    result.headTruncated &&
    result.tailWhole &&
    result.boxIsSelectedColor &&
    !result.beforeIsSelectedColor &&
    result.beforeBorderWidthPx >= 4 &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

LANGUAGE_SELECTION_CUSTOMIZATION_JS = r"""
const title = this.querySelector('.box-title-stack') || this;
let label = this.querySelector('[data-afield-language-label="true"]');
if (!label) {
    label = document.createElement('div');
    label.setAttribute('data-afield-language-label', 'true');
    title.appendChild(label);
}
label.textContent = "Python";
label.style.fontSize = "9px";
label.style.lineHeight = "1.1";
label.style.opacity = "0.58";
label.style.fontWeight = "500";
label.style.letterSpacing = "0";
label.style.textTransform = "none";
label.style.pointerEvents = "none";
label.style.userSelect = "none";
label.style.marginTop = "1px";
this.style.margin = "";
"""

LANGUAGE_SELECTION_BOX_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 3000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(75);
  }
  return predicate();
};
try {
  const target =
    [...document.querySelectorAll(".box")].find((candidate) => String(candidate.textContent || "").includes("LanguageSelectionRegression")) ||
    (window.selectedList && window.selectedList[0]) ||
    null;
  if (!target) return { ok: false, reason: "test box missing", boxCount: document.querySelectorAll(".box").length, errors };

  await waitFor(() => target.querySelector('[data-afield-language-label="true"]')?.textContent?.trim() === "Python", 3000);
  if (typeof window.selectBox === "function") window.selectBox(target);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();

  const selectedBefore = getComputedStyle(target, "::before");
  const boxStyle = getComputedStyle(target);
  const result = {
    selected: target.classList.contains("selected"),
    label: target.querySelector('[data-afield-language-label="true"]')?.textContent?.trim() || "",
    borderStyle: boxStyle.borderTopStyle,
    borderWidth: boxStyle.borderTopWidth,
    borderColor: boxStyle.borderColor,
    boxIsSelectedColor: /72,\s*201,\s*255/.test(boxStyle.borderColor),
    beforeBorderColor: selectedBefore.borderColor,
    beforeIsSelectedColor: /72,\s*201,\s*255/.test(selectedBefore.borderColor),
    errors,
  };
  result.ok = result.selected &&
    result.label === "Python" &&
    result.borderStyle !== "none" &&
    result.borderWidth !== "0px" &&
    result.boxIsSelectedColor &&
    !result.beforeIsSelectedColor &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

HISTORY_PANEL_OPEN_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 10000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(100);
  }
  return predicate();
};
try {
  const boxes = [...document.querySelectorAll(".box")];
  const box = (window.selectedList && window.selectedList[0]) ||
    boxes.find((candidate) => String(candidate.textContent || "").includes("HistoryPanelRegression")) ||
    boxes.at(-1) ||
    null;
  const uid = box ? (box.uid || box.getAttribute("uid") || box.getAttribute("data-uid") || "") : "";
  if (!box || !uid) return { ok: false, reason: "box not found", uid, boxCount: boxes.length, errors };

  if (typeof window.selectBox === "function") window.selectBox(box);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();
  if (typeof window.switchToProperty === "function") window.switchToProperty(uid, "code");
  await delay(400);

  const filename = window.currentDocumentFilename || "default";
  if (typeof window.switchToHistoryForFile !== "function") return { ok: false, reason: "switchToHistoryForFile missing", uid, filename, errors };
  window.switchToHistoryForFile(filename);

  const container = await waitFor(() => {
    const node = document.querySelector(".history-iframe-container");
    if (!node) return null;
    const style = getComputedStyle(node);
    return style.visibility !== "hidden" && Number(style.opacity || "0") > 0 ? node : null;
  }, 5000);
  const iframe = window.getHistoryIframeElement ? window.getHistoryIframeElement() : document.querySelector("#history-iframe");
  const historyDoc = await waitFor(() => {
    const doc = iframe && iframe.contentDocument;
    if (!doc || !doc.querySelector("#rail")) return null;
    const dots = doc.querySelectorAll("#rail [data-version-index]");
    const loading = doc.querySelector("#change-list .empty")?.textContent || "";
    return dots.length > 0 || !String(loading).includes("Loading") ? doc : null;
  }, 12000);
  if (!container || !iframe || !historyDoc) {
    const doc = iframe && iframe.contentDocument;
    return {
      ok: false,
      reason: "history iframe did not load",
      uid,
      filename,
      hasContainer: !!container,
      hasIframe: !!iframe,
      iframeSrc: iframe ? iframe.getAttribute("src") || "" : "",
      iframeLocation: (() => { try { return iframe && iframe.contentWindow ? iframe.contentWindow.location.href : ""; } catch (_) { return "unavailable"; } })(),
      docReadyState: doc ? doc.readyState || "" : "",
      docTitle: doc ? doc.title || "" : "",
      docBodyText: doc && doc.body ? String(doc.body.textContent || "").trim().slice(0, 240) : "",
      errors
    };
  }

  function readResult() {
    const rail = historyDoc.querySelector("#rail");
    const changeList = historyDoc.querySelector("#change-list");
    const result = {
      uid,
      filename,
      iframeSrc: iframe.getAttribute("src") || "",
      containerVisible: true,
      dotCount: historyDoc.querySelectorAll("#rail [data-version-index]").length,
      activeDotCount: historyDoc.querySelectorAll("#rail .dot.active").length,
      targetVersion: historyDoc.querySelector("#target-version")?.textContent?.trim() || "",
      targetMeta: historyDoc.querySelector("#target-meta")?.textContent?.trim() || "",
      metricBoxes: historyDoc.querySelector("#metric-boxes")?.textContent?.trim() || "",
      hasRefresh: !!historyDoc.querySelector("#refresh-btn"),
      hasClose: !!historyDoc.querySelector("#close-btn"),
      hasSearch: !!historyDoc.querySelector("#history-search-input"),
      railWidth: rail ? Math.round(rail.getBoundingClientRect().width || 0) : 0,
      changeListText: changeList ? String(changeList.textContent || "").trim().slice(0, 160) : "",
      errors,
    };
    const versionNumber = Number(String(result.targetVersion || "").replace("#", ""));
    const metricBoxCount = Number.parseInt(String(result.metricBoxes || "0"), 10) || 0;
    const targetMetaBoxMatch = String(result.targetMeta || "").match(/(\d+)\s+box(?:es)?/);
    const targetMetaBoxCount = targetMetaBoxMatch ? Number.parseInt(targetMetaBoxMatch[1], 10) || 0 : 0;
    result.ok = result.iframeSrc.includes("/history") &&
      Number.isFinite(versionNumber) &&
      versionNumber >= 0 &&
      (metricBoxCount >= 1 || targetMetaBoxCount >= 1) &&
      result.targetMeta.length > 0 &&
      result.hasRefresh &&
      result.hasClose &&
      result.hasSearch &&
      result.railWidth > 0 &&
      !result.changeListText.includes("Loading document history") &&
      result.errors.length === 0;
    return result;
  }

  let result = readResult();
  const savedDeadline = Date.now() + 30000;
  while (!result.ok && Date.now() < savedDeadline) {
    historyDoc.querySelector("#refresh-btn")?.click();
    await delay(1000);
    result = readResult();
  }

  const dots = [...historyDoc.querySelectorAll("#rail [data-version-index]")];
  const latestDot = dots.at(-1);
  if (latestDot) latestDot.click();
  historyDoc.querySelector(".rail-zoom-btn[data-zoom='in']")?.click();
  const search = historyDoc.querySelector("#history-search-input");
  if (search) {
    search.value = "history";
    search.dispatchEvent(new Event("input", { bubbles: true }));
  }
  await delay(350);
  if (result.ok) result = readResult();
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

HISTORY_PANEL_CLOSE_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 5000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(75);
  }
  return predicate();
};
try {
  const iframe = window.getHistoryIframeElement ? window.getHistoryIframeElement() : document.querySelector("#history-iframe");
  const doc = iframe && iframe.contentDocument;
  const close = doc && doc.querySelector("#close-btn");
  if (!iframe || !doc || !close) return { ok: false, reason: "history close button missing", hasIframe: !!iframe, hasDoc: !!doc, errors };
  close.click();
  const hidden = await waitFor(() => {
    const container = document.querySelector(".history-iframe-container");
    if (!container) return false;
    const style = getComputedStyle(container);
    return style.visibility === "hidden" || Number(style.opacity || "1") === 0;
  }, 5000);
  const ed = window.globalEditor;
  if (ed && typeof ed.focus === "function") {
    ed.focus();
    await waitFor(() => typeof ed.hasTextFocus === "function" && ed.hasTextFocus(), 1200);
  }
  const result = {
    hidden: !!hidden,
    iframeSrc: iframe.getAttribute("src") || "",
    editorFocus: ed && typeof ed.hasTextFocus === "function" ? ed.hasTextFocus() : null,
    errors,
  };
  result.ok = result.hidden &&
    result.iframeSrc === "" &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

VISIONOS_SHARED_HISTORY_PANEL_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 15000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(100);
  }
  return predicate();
};
try {
  const filename = window.currentDocumentFilename || "default";
  const context = `ui-regression-shared-history-${Date.now()}`;
  const makeProjection = (mode) => {
    const frame = document.createElement("iframe");
    const url = new URL("/index.html", window.location.href);
    url.searchParams.set("file", filename);
    url.searchParams.set("shaderSelectionContext", context);
    url.searchParams.set(mode, "1");
    if (mode === "noeditor") url.searchParams.set("transparent", "1");
    frame.src = url.toString();
    frame.dataset.projection = mode;
    frame.style.position = "fixed";
    frame.style.border = "0";
    frame.style.background = "transparent";
    document.body.appendChild(frame);
    return frame;
  };

  const canvasFrame = makeProjection("noeditor");
  Object.assign(canvasFrame.style, { inset: "0", width: "100vw", height: "100vh", zIndex: "20000" });
  const editorFrame = makeProjection("editorOnly");
  Object.assign(editorFrame.style, { left: "0", top: "0", width: "1px", height: "1px", opacity: "0", zIndex: "19999" });

  const ready = await waitFor(() => {
    try {
      return canvasFrame.contentWindow?.fieldBackdoorUiReady === true &&
        editorFrame.contentWindow?.fieldBackdoorUiReady === true &&
        typeof editorFrame.contentWindow?.showDocumentHistory === "function";
    } catch (_) { return false; }
  }, 20000);
  if (!ready) {
    return {
      ok: false,
      reason: "paired projections did not become ready",
      canvasReady: canvasFrame.contentWindow?.fieldBackdoorUiReady,
      editorReady: editorFrame.contentWindow?.fieldBackdoorUiReady,
      hasCommand: typeof editorFrame.contentWindow?.showDocumentHistory === "function",
      errors,
    };
  }

  // fieldBackdoorUiReady means the page is initialized; allow the two hello messages to reach
  // the server and join their shared context before sending an intentionally ephemeral intent.
  await delay(1500);
  editorFrame.contentWindow.showDocumentHistory();
  const historyContainer = await waitFor(() => {
    const node = canvasFrame.contentDocument?.querySelector(".history-iframe-container");
    if (!node) return null;
    const style = canvasFrame.contentWindow.getComputedStyle(node);
    return style.visibility !== "hidden" && Number(style.opacity || "0") > 0 ? node : null;
  }, 8000);
  const historyFrame = canvasFrame.contentDocument?.querySelector("#history-iframe");
  const historyReady = await waitFor(() => {
    const doc = historyFrame?.contentDocument;
    return doc?.querySelector("#rail") && doc?.querySelector("#close-btn") ? doc : null;
  }, 15000);
  const editorHistory = editorFrame.contentDocument?.querySelector(".history-iframe-container");
  const editorHistoryStyle = editorHistory ? editorFrame.contentWindow.getComputedStyle(editorHistory) : null;
  const bounds = historyContainer?.getBoundingClientRect();
  const result = {
    filename,
    canvasMode: canvasFrame.contentWindow?.fieldDisplayMode || "",
    editorMode: editorFrame.contentWindow?.fieldDisplayMode || "",
    canvasHistoryVisible: !!historyContainer,
    canvasHistorySrc: historyFrame?.getAttribute("src") || "",
    canvasHistoryLoaded: !!historyReady,
    canvasHistoryWidth: Math.round(bounds?.width || 0),
    editorHistoryVisible: !!editorHistoryStyle && editorHistoryStyle.visibility !== "hidden" && Number(editorHistoryStyle.opacity || "0") > 0,
    errors,
  };
  result.ok = result.canvasMode === "no-editor" &&
    result.editorMode === "editor-only" &&
    result.canvasHistoryVisible &&
    result.canvasHistorySrc.includes("/history") &&
    result.canvasHistoryLoaded &&
    result.canvasHistoryWidth >= Math.round(window.innerWidth * 0.8) &&
    !result.editorHistoryVisible &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

MACRO_TRANSCRIPT_PANEL_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 12000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(100);
  }
  return predicate();
};
const panelVisible = (panel) => panel && panel.classList.contains("is-visible") && getComputedStyle(panel).display !== "none";
try {
  const boxes = [...document.querySelectorAll(".box")];
  const box = (window.selectedList && window.selectedList[0]) ||
    boxes.find((candidate) => String(candidate.textContent || "").includes("MacroTranscriptRegression")) ||
    boxes.at(-1) ||
    null;
  const uid = box ? (box.uid || box.getAttribute("uid") || box.getAttribute("data-uid") || "") : "";
  if (!box || !uid) return { ok: false, reason: "box not found", uid, boxCount: boxes.length, errors };
  if (typeof window.macroTranscriptPanel !== "function") return { ok: false, reason: "macroTranscriptPanel missing", uid, errors };

  if (typeof window.selectBox === "function") window.selectBox(box);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();
  window.macroTranscriptPanel();

  const panel = await waitFor(() => {
    const node = document.querySelector("#macro-recorder-panel");
    return panelVisible(node) ? node : null;
  }, 5000);
  if (!panel) return { ok: false, reason: "macro panel did not open", uid, errors };

  const rowReady = await waitFor(() => {
    const rows = [...panel.querySelectorAll(".macro-recorder-transcript-row")];
    const selectable = rows.find((row) => {
      const input = row.querySelector("input[data-transcript-index]");
      return input && !input.disabled;
    });
    return rows.length > 0 && selectable ? { rows, selectable } : null;
  }, 15000);
  const seedButton = await waitFor(() =>
    [...panel.querySelectorAll("[data-role='document-list'] button")]
      .find((button) => button.getAttribute("data-macro-name") === "ui-regression-panel"),
    12000
  );
  const slowButton = await waitFor(() =>
    [...panel.querySelectorAll("[data-role='document-list'] button")]
      .find((button) => button.getAttribute("data-macro-name") === "ui-regression-panel-slow"),
    12000
  );
  const batchButton = await waitFor(() =>
    [...panel.querySelectorAll("[data-role='document-list'] button")]
      .find((button) => button.getAttribute("data-macro-name") === "ui-regression-panel-batch"),
    12000
  );

  if (!rowReady || !seedButton || !slowButton || !batchButton) {
    return {
      ok: false,
      reason: "macro panel did not render seeded transcript/macro state",
      uid,
      visible: panelVisible(panel),
      rowCount: panel.querySelectorAll(".macro-recorder-transcript-row").length,
      documentMacros: [...panel.querySelectorAll("[data-role='document-list'] button")].map((button) => button.getAttribute("data-macro-name") || button.textContent.trim()),
      pageText: panel.querySelector("[data-role='transcript-page']")?.textContent?.trim() || "",
      statusText: panel.querySelector("[data-role='status']")?.textContent?.trim() || "",
      errors
    };
  }

  const selectableInput = rowReady.selectable.querySelector("input[data-transcript-index]");
  const selectableIndex = selectableInput.getAttribute("data-transcript-index") || "";
  selectableInput.click();
  await waitFor(() => (panel.querySelector("[data-role='transcript-selection']")?.textContent || "").includes("selected"), 3000);

  const details = rowReady.selectable.querySelector("details[data-transcript-detail-index]");
  if (details) {
    details.open = true;
    details.dispatchEvent(new Event("toggle", { bubbles: true }));
  }

  const nameInput = panel.querySelector("[data-role='name']");
  nameInput.value = "ui-regression-selection";
  nameInput.dispatchEvent(new Event("input", { bubbles: true }));
  panel.querySelector("[data-action='save-selected']")?.click();
  const savedButton = await waitFor(() =>
    [...panel.querySelectorAll("[data-role='document-list'] button")]
      .find((button) => button.getAttribute("data-macro-name") === "ui-regression-selection"),
    12000
  );

  seedButton.click();
  const contentLoaded = await waitFor(() => {
    const text = panel.querySelector("[data-role='content']")?.value || "";
    return text.includes("ui-regression-panel") && text.includes("operations:");
  }, 5000);
  const macroLaunchToast = [...document.querySelectorAll(".field-toast, .bubble")]
    .some((node) => String(node.textContent || "").includes("Macro 'ui-regression-panel' launch"));

  let macroPaletteHasBatch = false;
  if (typeof window.openAnywherePalette === "function") {
    window.openAnywherePalette();
    const paletteInput = await waitFor(() => document.querySelector(".afield-palette-input"), 3000);
    if (paletteInput) {
      paletteInput.value = "ui-regression-panel-batch";
      paletteInput.dispatchEvent(new Event("input", { bubbles: true }));
      macroPaletteHasBatch = !!(await waitFor(() =>
        [...document.querySelectorAll(".afield-palette-row")]
          .some((row) => String(row.textContent || "").includes("Run macro: ui-regression-panel-batch")),
        8000
      ));
      paletteInput.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true, cancelable: true }));
      await delay(150);
    }
  }

  const batchButtonForRun = await waitFor(() =>
    [...panel.querySelectorAll("[data-role='document-list'] button")]
      .find((button) => button.getAttribute("data-macro-name") === "ui-regression-panel-batch"),
    5000
  );
  if (batchButtonForRun) batchButtonForRun.click();
  const batchContentLoaded = await waitFor(() => {
    const text = panel.querySelector("[data-role='content']")?.value || "";
    return text.includes("ui-regression-panel-batch") && text.includes("Thread.sleep(1200)");
  }, 5000);
  const batchRunButton = panel.querySelector("[data-action='run']");
  const batchRunStart = Date.now();
  if (batchRunButton) batchRunButton.click();
  const batchMacroFeedbackAt = await waitFor(() => {
    const text = panel.querySelector("[data-role='feedback']")?.textContent?.trim() || "";
    return text.includes("Ran macro 'ui-regression-panel-batch'") ? Date.now() : 0;
  }, 8000);
  const batchMacroElapsedMs = batchMacroFeedbackAt ? batchMacroFeedbackAt - batchRunStart : -1;
  const batchMacroAwaitedLaunchGroup = batchMacroElapsedMs >= 900;

  const slowButtonForRun = await waitFor(() =>
    [...panel.querySelectorAll("[data-role='document-list'] button")]
      .find((button) => button.getAttribute("data-macro-name") === "ui-regression-panel-slow"),
    5000
  );
  if (slowButtonForRun) slowButtonForRun.click();
  const slowContentLoaded = await waitFor(() => {
    const text = panel.querySelector("[data-role='content']")?.value || "";
    return text.includes("ui-regression-panel-slow") && text.includes("millis: 3000");
  }, 5000);
  const runButton = panel.querySelector("[data-action='run']");
  const slowRunStart = Date.now();
  if (runButton) runButton.click();
  const slowMacroLaunchToastAt = await waitFor(() => {
    const hit = [...document.querySelectorAll(".field-toast, .bubble")]
      .some((node) => String(node.textContent || "").includes("Macro 'ui-regression-panel-slow' launch"));
    return hit ? Date.now() : 0;
  }, 1500);
  const slowMacroFeedbackAtToast = panel.querySelector("[data-role='feedback']")?.textContent?.trim() || "";
  const slowMacroLaunchToastQuick = !!slowMacroLaunchToastAt && slowMacroLaunchToastAt - slowRunStart < 1500;
  const slowMacroReplyPendingAtToast = !slowMacroFeedbackAtToast.includes("Ran macro 'ui-regression-panel-slow'");

  const rowSummaries = [...panel.querySelectorAll(".macro-recorder-transcript-summary")]
    .map((node) => String(node.textContent || "").trim())
    .filter(Boolean)
    .slice(0, 5);
  const pageText = panel.querySelector("[data-role='transcript-page']")?.textContent?.trim() || "";
  const selectionText = panel.querySelector("[data-role='transcript-selection']")?.textContent?.trim() || "";
  const feedbackText = panel.querySelector("[data-role='feedback']")?.textContent?.trim() || "";
  const contentText = panel.querySelector("[data-role='content']")?.value || "";
  const previewText = panel.querySelector("[data-role='preview']")?.textContent?.trim() || "";
  const documentMacros = [...panel.querySelectorAll("[data-role='document-list'] button")]
    .map((button) => button.getAttribute("data-macro-name") || button.textContent.trim());
  const rect = panel.getBoundingClientRect();

  panel.querySelector("[data-action='close']")?.click();
  await delay(250);
  const closed = !panel.classList.contains("is-visible");
  if (closed) {
    window.macroTranscriptPanel();
    await waitFor(() => panelVisible(panel), 3000);
  }
  const reopened = panelVisible(panel);

  const result = {
    uid,
    rowCount: panel.querySelectorAll(".macro-recorder-transcript-row").length,
    selectableIndex,
    rowSummaries,
    pageText,
    selectionText,
    feedbackText,
    documentMacros,
    contentLoaded: !!contentLoaded,
    contentHasFixture: contentText.includes("ui-regression-panel"),
    previewHasFixture: previewText.includes("ui-regression-panel") || previewText.includes("create"),
    macroLaunchToast,
    macroPaletteHasBatch,
    batchContentLoaded: !!batchContentLoaded,
    batchMacroElapsedMs,
    batchMacroAwaitedLaunchGroup,
    slowContentLoaded: !!slowContentLoaded,
    slowMacroLaunchToastQuick,
    slowMacroReplyPendingAtToast,
    slowMacroFeedbackAtToast,
    detailOpen: !!(details && details.open),
    savedSelectionMacro: !!savedButton,
    width: Math.round(rect.width || 0),
    height: Math.round(rect.height || 0),
    closed,
    reopened,
    errors,
  };
  result.ok = result.rowCount > 0 &&
    !!result.selectableIndex &&
    result.selectionText.includes("selected") &&
    result.savedSelectionMacro &&
    result.documentMacros.includes("ui-regression-panel") &&
    result.documentMacros.includes("ui-regression-selection") &&
    result.contentLoaded &&
    result.contentHasFixture &&
    result.previewHasFixture &&
    result.macroLaunchToast &&
    result.macroPaletteHasBatch &&
    result.batchContentLoaded &&
    result.batchMacroAwaitedLaunchGroup &&
    result.slowContentLoaded &&
    result.slowMacroLaunchToastQuick &&
    result.slowMacroReplyPendingAtToast &&
    result.width > 0 &&
    result.height > 0 &&
    result.closed &&
    result.reopened &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

MACRO_RECORDER_ROUNDTRIP_JS = r"""
// Record through the Macro Recorder panel, save, and replay the recording as a copy: the copy
// must be the recorded boxes again (names, code, sizes, connection), shifted by the offset.
// Then Step replays one operation alone. Real canvas paths: newBox(), set-string, -connect, set-rect.
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 12000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(100);
  }
  return predicate();
};
try {
  const m = await import("/afield.mjs");
  const liveBoxes = () => [...document.querySelectorAll(".box")].filter((b) => b.uid && b.uid !== "root");
  const uids = () => new Set(liveBoxes().map((b) => b.uid));
  // A box is placed by a translate transform; its frame is kept on the element as data_x/y/w/h.
  const frameOf = (b) => ({ x: Math.round(b.data_x), y: Math.round(b.data_y), w: Math.round(b.data_w), h: Math.round(b.data_h) });
  window.macroTranscriptPanel();
  const panel = await waitFor(() => {
    const node = document.querySelector("#macro-recorder-panel.field-panel.is-visible");
    return node && getComputedStyle(node).display !== "none" ? node : null;
  }, 5000);
  if (!panel) return { ok: false, reason: "panel did not open as a FieldPanel", errors };
  panel.querySelector("[data-action='start']").click();
  await waitFor(() => panel.querySelector("[data-role='status']").classList.contains("is-recording"), 5000);

  const before = uids();
  m.newBox({ name: "RoundTripSource", frame: { x: 140, y: 140, w: 180, h: 80 }, code: "println(\"source\")" });
  const a = await waitFor(() => [...uids()].find((u) => !before.has(u)), 5000);
  const afterA = uids();
  m.newBox({ name: "RoundTripSink", frame: { x: 380, y: 140, w: 180, h: 80 } });
  const b = await waitFor(() => [...uids()].find((u) => !afterA.has(u)), 5000);
  if (!a || !b) return { ok: false, reason: "boxes were not created", errors };
  await delay(300);
  m.send("set-string", { uid: b, property: "code", value: "println(\"sink\")" });
  await delay(300);
  m.send("perform-action", { uid_currentSelection: [a, b], uid_action: "-connect", uid_property: "code" });
  await delay(300);
  m.send("set-rect", { uid: b, property: "frame", value: { x: 400, y: 220, w: 180, h: 80 } });
  await delay(800);

  const name = panel.querySelector("[data-role='name']");
  name.value = "ui-roundtrip";
  name.dispatchEvent(new Event("input", { bubbles: true }));
  panel.querySelector("[data-action='save']").click();
  const yaml = await waitFor(() => {
    const text = panel.querySelector("[data-role='content']").value || "";
    return text.includes("ui-roundtrip") && text.includes("operations:") ? text : "";
  }, 8000);
  const verbs = [...String(yaml).matchAll(/^  - ([a-z-]+):/gm)].map((match) => match[1]).filter((v) => v !== "wait");
  const row = await waitFor(() => panel.querySelector("[data-role='document-list'] .macro-recorder-item[data-macro-row='ui-roundtrip']"), 8000);
  const previewText = panel.querySelector("[data-role='preview']").textContent || "";

  // Replay as a copy, 300 below.
  panel.querySelector("[data-role='as-copy']").checked = true;
  panel.querySelector("[data-role='offset-y']").value = "300";
  const beforeCopy = uids();
  panel.querySelector("[data-action='run']").click();
  const copyFeedback = await waitFor(() => {
    const text = panel.querySelector("[data-role='feedback']").textContent || "";
    return text.includes("Ran macro 'ui-roundtrip'") ? text : "";
  }, 12000);
  await waitFor(() => [...uids()].filter((u) => !beforeCopy.has(u)).length >= 2, 5000);
  await delay(600);
  const byUid = new Map(liveBoxes().map((box) => [box.uid, box]));
  const copies = [...uids()].filter((u) => !beforeCopy.has(u)).map((u) => byUid.get(u));
  const title = (box) => String(box.name || "").trim();
  const matchCopy = (uid) => {
    const original = byUid.get(uid);
    const f = frameOf(original);
    const copy = copies.find((c) => title(c) === title(original));
    if (!copy) return { found: false };
    const g = frameOf(copy);
    return { found: true, sameSize: g.w === f.w && g.h === f.h, dx: g.x - f.x, dy: g.y - f.y };
  };
  const sourceCopy = matchCopy(a);
  const sinkCopy = matchCopy(b);

  // Step: one operation replays alone (as a copy: one more box).
  const beforeStep = uids().size;
  panel.querySelector("[data-action='step-reset']").click();
  await delay(100);
  panel.querySelector("[data-action='step']").click();
  const stepFeedback = await waitFor(() => {
    const text = panel.querySelector("[data-role='feedback']").textContent || "";
    return text.includes("step 1 of") ? text : "";
  }, 8000);
  await waitFor(() => uids().size === beforeStep + 1, 4000);
  const afterStep = uids().size;
  const stepStatus = panel.querySelector("[data-role='step-status']").textContent || "";

  const result = {
    a, b, verbs, previewText: previewText.slice(0, 300),
    rowHasActions: !!(row && row.querySelector("[data-row-action='run']") && row.querySelector("[data-row-action='rename']") && row.querySelector("[data-row-action='delete']")),
    copyFeedback, sourceCopy, sinkCopy, stepFeedback, beforeStep, afterStep, stepStatus, errors,
  };
  // The sink's move lands after the connect, or folds into the sink's create when the server
  // handles it first; either way the recording ends as the same document.
  const verbsOk = JSON.stringify(verbs) === JSON.stringify(["create", "create", "connect"]) ||
    JSON.stringify(verbs) === JSON.stringify(["create", "create", "connect", "move"]);
  result.ok = verbsOk &&
    result.previewText.includes("create") &&
    result.rowHasActions &&
    !!copyFeedback && copyFeedback.includes("errors=0") &&
    sourceCopy.found && sourceCopy.sameSize && sourceCopy.dx === 0 && sourceCopy.dy === 300 &&
    sinkCopy.found && sinkCopy.sameSize && sinkCopy.dx === 0 && sinkCopy.dy === 300 &&
    !!stepFeedback && afterStep === beforeStep + 1 && stepStatus.includes("step 2") &&
    errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

INLINE_VISUALIZERS_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 15000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(100);
  }
  return predicate();
};
try {
  const ed = window.globalEditor;
  const boxes = [...document.querySelectorAll(".box")];
  const box = (window.selectedList && window.selectedList[0]) ||
    boxes.find((candidate) => String(candidate.textContent || "").includes("InlineVisualizersRegression")) ||
    boxes.at(-1) ||
    null;
  const uid = box ? (box.uid || box.getAttribute("uid") || box.getAttribute("data-uid") || "") : "";
  if (!ed) return { ok: false, reason: "globalEditor missing", errors };
  if (!box || !uid) return { ok: false, reason: "box not found", uid, boxCount: boxes.length, errors };

  if (typeof window.selectBox === "function") window.selectBox(box);
  if (typeof window.selectionContextChanged === "function") window.selectionContextChanged();
  if (typeof window.switchToProperty === "function") window.switchToProperty(uid, "code");
  ed.focus();

  const ready = await waitFor(() => {
    const outputs = [...document.querySelectorAll(".execution_output")];
    const svgs = outputs.flatMap((node) => [...node.querySelectorAll("svg")]);
    const text = outputs.map((node) => String(node.textContent || "")).join("\n");
    const html = outputs.map((node) => String(node.innerHTML || "")).join("\n");
    const rects = outputs.map((node) => node.getBoundingClientRect());
    const visible = rects.filter((rect) => rect.width > 0 && rect.height > 0).length;
    const code = ed.getModel() ? String(ed.getModel().getValue() || "") : "";
    const hasHistogramCall = code.includes(".histogram(");
    const hasHistoryCall = code.includes(".history(");
    const hasStatsCall = code.includes(".stats(");
    const hasPianoRollCall = code.includes(".pianoRoll(");
    const hasPianoRollSvg = text.includes("Piano Roll") || html.includes("notes") || html.includes("Waiting for notes");
    const hasStatsText = /mean|median|std|count|min|max/i.test(text);
    const hasChartSvg = svgs.length >= 3;
    return hasHistogramCall && hasHistoryCall && hasStatsCall && hasPianoRollCall && hasChartSvg && visible >= 3
      ? { outputs, svgs, text, html, visible, hasPianoRollSvg, hasStatsText, code }
      : null;
  }, 20000);

  const outputs = [...document.querySelectorAll(".execution_output")];
  const svgs = outputs.flatMap((node) => [...node.querySelectorAll("svg")]);
  const rects = outputs.map((node) => node.getBoundingClientRect());
  const text = outputs.map((node) => String(node.textContent || "")).join("\n");
  const html = outputs.map((node) => String(node.innerHTML || "")).join("\n");
  const fieldErrors = [...document.querySelectorAll(".kotlin-error, .field-error, .error")]
    .map((node) => String(node.textContent || "").trim())
    .filter(Boolean)
    .slice(0, 6);
  const result = {
    uid,
    outputCount: outputs.length,
    svgCount: svgs.length,
    visibleCount: rects.filter((rect) => rect.width > 0 && rect.height > 0).length,
    widths: rects.map((rect) => Math.round(rect.width || 0)).slice(0, 6),
    heights: rects.map((rect) => Math.round(rect.height || 0)).slice(0, 6),
    hasHistogramCall: ed.getModel() ? ed.getModel().getValue().includes(".histogram(") : false,
    hasHistoryCall: ed.getModel() ? ed.getModel().getValue().includes(".history(") : false,
    hasStatsCall: ed.getModel() ? ed.getModel().getValue().includes(".stats(") : false,
    hasPianoRollCall: ed.getModel() ? ed.getModel().getValue().includes(".pianoRoll(") : false,
    hasPianoRollSvg: text.includes("Piano Roll") || html.includes("notes") || html.includes("Waiting for notes"),
    hasStatsText: /mean|median|std|count|min|max/i.test(text),
    editorFocus: ed.hasTextFocus(),
    fieldErrors,
    errors,
  };
  result.ok = !!ready &&
    result.svgCount >= 3 &&
    result.visibleCount >= 3 &&
    result.hasHistogramCall &&
    result.hasHistoryCall &&
    result.hasStatsCall &&
    result.hasPianoRollCall &&
    result.hasPianoRollSvg &&
    result.editorFocus &&
    result.fieldErrors.length === 0 &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

FOCUS_KEYBOARD_CONTRACT_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 5000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(75);
  }
  return predicate();
};
const paletteVisible = () => {
  const palette = document.querySelector(".afield-palette");
  return palette ? getComputedStyle(palette).display !== "none" : false;
};
const activeRow = () => document.querySelector(".afield-palette-row.is-active");
const activeIndex = () => activeRow() ? Number(activeRow().getAttribute("data-index") || "-1") : -1;
const keyCodes = { ArrowDown: 40, ArrowUp: 38, Escape: 27, Enter: 13 };
const dispatchKey = (target, key) => {
  target.focus?.();
  const event = new KeyboardEvent("keydown", {
    key,
    code: key,
    keyCode: keyCodes[key] || 0,
    which: keyCodes[key] || 0,
    bubbles: true,
    cancelable: true,
    composed: true,
  });
  target.dispatchEvent(event);
  return event.defaultPrevented;
};
try {
  const ed = window.globalEditor;
  if (!ed) return { ok: false, reason: "globalEditor missing", errors };
  if (typeof window.openFieldCommandPalette !== "function") return { ok: false, reason: "openFieldCommandPalette missing", errors };

  ed.focus();
  window.__uiFocusKeyboardActionRan = false;
  window.__uiFocusKeyboardActionThis = "";
  ed.addAction({
    id: "ui-focus-keyboard-action",
    label: "UI Focus Keyboard Action",
    run: function(editorArg) {
      window.__uiFocusKeyboardActionRan = editorArg === ed;
      window.__uiFocusKeyboardActionThis = this && this.id || "";
      ed.focus();
    },
  });

  window.openFieldCommandPalette({ includeEditor: true, editor: ed });
  const input = await waitFor(() => document.querySelector(".afield-palette-input"), 3000);
  if (!input) return { ok: false, reason: "palette input missing", errors };
  await waitFor(() => document.querySelectorAll(".afield-palette-row").length >= 2, 5000);
  const startIndex = activeIndex();
  dispatchKey(input, "ArrowDown");
  await waitFor(() => activeIndex() === startIndex + 1, 2000);
  const downIndex = activeIndex();
  dispatchKey(input, "ArrowUp");
  await waitFor(() => activeIndex() === startIndex, 2000);
  const upIndex = activeIndex();
  const escapePrevented = dispatchKey(input, "Escape");
  await waitFor(() => !paletteVisible(), 3000);
  await waitFor(() => ed.hasTextFocus(), 3000);
  const escapeClosed = !paletteVisible();
  const focusAfterEscape = ed.hasTextFocus();

  window.openFieldCommandPalette({ includeEditor: true, editor: ed });
  const input2 = await waitFor(() => document.querySelector(".afield-palette-input"), 3000);
  input2.value = "ui focus keyboard action";
  input2.dispatchEvent(new Event("input", { bubbles: true }));
  await waitFor(() => {
    const row = activeRow();
    return row && String(row.textContent || "").toLowerCase().includes("ui focus keyboard action");
  }, 5000);
  const rowsBeforeEnter = [...document.querySelectorAll(".afield-palette-row")]
    .map((row) => String(row.textContent || "").trim())
    .slice(0, 5);
  const enterPrevented = dispatchKey(input2, "Enter");
  await waitFor(() => window.__uiFocusKeyboardActionRan && !paletteVisible() && ed.hasTextFocus(), 3000);

  const result = {
    startIndex,
    downIndex,
    upIndex,
    escapeClosed,
    escapePrevented,
    focusAfterEscape,
    rowsBeforeEnter,
    enterPrevented,
    enterRan: !!window.__uiFocusKeyboardActionRan,
    actionThis: window.__uiFocusKeyboardActionThis,
    paletteVisible: paletteVisible(),
    editorFocus: ed.hasTextFocus(),
    errors,
  };
  result.ok = result.startIndex === 0 &&
    result.downIndex === 1 &&
    result.upIndex === 0 &&
    result.escapeClosed &&
    result.escapePrevented &&
    result.focusAfterEscape &&
    result.enterRan &&
    result.enterPrevented &&
    result.actionThis === "ui-focus-keyboard-action" &&
    !result.paletteVisible &&
    result.editorFocus &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

FOCUS_KEYBOARD_SETUP_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 5000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(75);
  }
  return predicate();
};
try {
  const ed = window.globalEditor;
  if (!ed) return { ok: false, reason: "globalEditor missing", errors };
  if (typeof window.openFieldCommandPalette !== "function") return { ok: false, reason: "openFieldCommandPalette missing", errors };
  ed.focus();
  window.__uiFocusKeyboardActionRan = false;
  window.__uiFocusKeyboardActionThis = "";
  ed.addAction({
    id: "ui-focus-keyboard-action",
    label: "UI Focus Keyboard Action",
    run: function(editorArg) {
      window.__uiFocusKeyboardActionRan = editorArg === ed;
      window.__uiFocusKeyboardActionThis = this && this.id || "";
      ed.focus();
    },
  });
  window.openFieldCommandPalette({ includeEditor: true, editor: ed });
  const input = await waitFor(() => document.querySelector(".afield-palette-input"), 3000);
  if (!input) return { ok: false, reason: "palette input missing", errors };
  input.focus();
  const rowCount = await waitFor(() => document.querySelectorAll(".afield-palette-row").length >= 2 ? document.querySelectorAll(".afield-palette-row").length : 0, 5000);
  const active = document.querySelector(".afield-palette-row.is-active");
  const result = {
    rowCount,
    activeIndex: active ? Number(active.getAttribute("data-index") || "-1") : -1,
    inputFocused: document.activeElement === input,
    errors,
  };
  result.ok = result.rowCount >= 2 && result.activeIndex === 0 && result.inputFocused && result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

FOCUS_KEYBOARD_ACTIVE_JS = r"""
const expected = Number(window.__uiFocusExpectedActiveIndex);
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
try {
  const active = document.querySelector(".afield-palette-row.is-active");
  const input = document.querySelector(".afield-palette-input");
  const result = {
    expected,
    activeIndex: active ? Number(active.getAttribute("data-index") || "-1") : -1,
    activeText: active ? String(active.textContent || "").trim() : "",
    inputFocused: document.activeElement === input,
    paletteVisible: (() => {
      const palette = document.querySelector(".afield-palette");
      return palette ? getComputedStyle(palette).display !== "none" : false;
    })(),
    errors,
  };
  result.ok = Number.isFinite(result.expected) &&
    result.paletteVisible &&
    result.activeIndex === expected &&
    result.inputFocused &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

FOCUS_KEYBOARD_ESCAPE_ASSERT_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 3000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(75);
  }
  return predicate();
};
try {
  const ed = window.globalEditor;
  await waitFor(() => {
    const palette = document.querySelector(".afield-palette");
    return palette && getComputedStyle(palette).display === "none";
  }, 3000);
  await waitFor(() => ed && ed.hasTextFocus && ed.hasTextFocus(), 3000);
  const palette = document.querySelector(".afield-palette");
  const result = {
    paletteVisible: palette ? getComputedStyle(palette).display !== "none" : null,
    editorFocus: ed && ed.hasTextFocus ? ed.hasTextFocus() : false,
    errors,
  };
  result.ok = result.paletteVisible === false && result.editorFocus && result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

FOCUS_KEYBOARD_ENTER_SETUP_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 5000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(75);
  }
  return predicate();
};
try {
  const ed = window.globalEditor;
  if (!ed || typeof window.openFieldCommandPalette !== "function") return { ok: false, reason: "palette/editor missing", errors };
  window.__uiFocusKeyboardActionRan = false;
  window.__uiFocusKeyboardActionThis = "";
  ed.focus();
  window.openFieldCommandPalette({ includeEditor: true, editor: ed });
  const input = await waitFor(() => document.querySelector(".afield-palette-input"), 3000);
  if (!input) return { ok: false, reason: "palette input missing", errors };
  input.value = "ui focus keyboard action";
  input.dispatchEvent(new Event("input", { bubbles: true }));
  input.focus();
  const active = await waitFor(() => {
    const row = document.querySelector(".afield-palette-row.is-active");
    return row && String(row.textContent || "").toLowerCase().includes("ui focus keyboard action") ? row : null;
  }, 5000);
  const rows = [...document.querySelectorAll(".afield-palette-row")].map((row) => String(row.textContent || "").trim()).slice(0, 5);
  const result = {
    hasActive: !!active,
    rows,
    inputFocused: document.activeElement === input,
    errors,
  };
  result.ok = result.hasActive && result.inputFocused && result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""

FOCUS_KEYBOARD_ENTER_ASSERT_JS = r"""
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
const errors = [];
const onError = (event) => errors.push(String(event.error && (event.error.stack || event.error.message) || event.message || event));
window.addEventListener("error", onError);
const waitFor = async (predicate, timeoutMs = 3000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = predicate();
    if (value) return value;
    await delay(75);
  }
  return predicate();
};
try {
  const ed = window.globalEditor;
  await waitFor(() => window.__uiFocusKeyboardActionRan && ed && ed.hasTextFocus && ed.hasTextFocus(), 3000);
  const palette = document.querySelector(".afield-palette");
  const result = {
    enterRan: !!window.__uiFocusKeyboardActionRan,
    actionThis: window.__uiFocusKeyboardActionThis,
    paletteVisible: palette ? getComputedStyle(palette).display !== "none" : null,
    editorFocus: ed && ed.hasTextFocus ? ed.hasTextFocus() : false,
    errors,
  };
  result.ok = result.enterRan &&
    result.actionThis === "ui-focus-keyboard-action" &&
    result.paletteVisible === false &&
    result.editorFocus &&
    result.errors.length === 0;
  return result;
} finally {
  window.removeEventListener("error", onError);
}
"""


def shell_join(parts: list[str]) -> str:
    import shlex

    return shlex.join(parts)


def backdoor_command_prefix() -> list[str]:
    uv = shutil.which("uv")
    if uv:
        return [uv, "run", "--project", str(REPO_ROOT), "--group", "backdoor", "python"]
    return [sys.executable]


# `afield.lang.morpho` is not in Field's REPL intro, so the box's own `import` is what makes `MorphoCircuit`
# resolve — the only place in the suite where that is true. It is also as close to the reported bug as
# checked-in code gets: `MorphoCircuit.flines` is a top-level extension named exactly like the
# `SentenceDiagram.flines` that went missing, reached through the same `fl` prefix, which collides with
# flatMap/flatten/flatShaded in the backend's symbol index. A prefix with no stdlib collisions cannot
# reproduce the failure at all — that is why `d.flin` looked fine while `d.fl` filled with junk.
#
# The trailing `Vector3f()` is the backend gate, not a subject: named-argument completion inside it
# is produced by the AA backend and never by the K1 delegate, so it is how these tests prove they are
# measuring AA. It is a syntactically complete call, so it cannot disturb the parse of the lines above.
#
# RUNNING THESE: the Field this harness drives does not inherit a completion-sidecar URL, and without
# one the AA backend is simply absent. Export it, or the gate fails the test with "AA is not serving"
# (by design — silently grading the K1 fallback is what these were written to stop):
#     AFIELD_CODE_USE_SEMANTIC_SIDECAR_URL=http://127.0.0.1:17969 \
#       python3 tools/run_ui_regressions.py --port 9490 --id completion-box-own-import
COMPLETION_OWN_IMPORT_SNIPPET = """\
import afield.lang.morpho.*
val c: MorphoCircuit = TODO()
c.fl
c.sign
val warm = Vector3f()
"""

# A receiver whose type genuinely does not exist anywhere. The popup must say so by offering nothing —
# NOT by offering every stdlib extension that happens to start with "fl". Deliberately a made-up name
# rather than a real-but-unimported type: everything in Field's REPL intro now reaches the backend, so
# "unimported" no longer implies "unresolvable", and a fixture relying on that would quietly stop
# testing anything the day its package joined the intro.
COMPLETION_UNRESOLVED_SNIPPET = """\
val c: NoSuchTypeAnywhere = TODO()
c.fl
val warm = Vector3f()
"""

# Shared preamble for the two completion assertions below: drive the real fieldSuggest widget and
# read back what it actually rendered.
COMPLETION_SUGGEST_PRELUDE = r"""
const ed = window.globalEditor;
if (!ed) return { ok: false, reason: "globalEditor missing" };
const controller = ed._afieldSuggestController;
if (!controller) return { ok: false, reason: "fieldSuggest is not installed on the editor" };
const model = ed.getModel();
if (!model) return { ok: false, reason: "editor has no model" };

const rows = () =>
  Array.from(document.querySelectorAll(".afield-suggest-row .afield-suggest-label"))
    .map((node) => String(node.textContent || "").trim());
const sections = () =>
  Array.from(document.querySelectorAll(".afield-suggest-section"))
    .map((node) => String(node.textContent || "").trim());
// Rows in the Field-API groups render with their declaration keyword — the popup shows
// `fun bindPushConstant(name: String, …)`, not `bindPushConstant` — and a named argument renders as
// `x = `. Reduce a rendered label to the bare name so assertions can match on it.
const nameOf = (label) =>
  String(label)
    .replace(/^(?:fun|val|var|object|class)\s+/, "")
    .split("(")[0]
    .split(":")[0]
    .replace(/=\s*$/, "")
    .trim();

const lineContaining = (needle) => {
  for (let i = 1; i <= model.getLineCount(); i++) {
    if (model.getLineContent(i).includes(needle)) return i;
  }
  return -1;
};

// open() resolves as soon as the LOCAL items are on screen; the backend round trip (the AA sidecar,
// or the K1 fallback when AA declines) lands later through mergeLateItems. Waiting for
// baseItemsLoaded is the whole point — poll too early and the assertion races the thing it tests.
const completeAt = async (line, column) => {
  ed.focus();
  ed.setPosition({ lineNumber: line, column });
  await controller.open({ manual: true });
  const deadline = Date.now() + 20000;
  while (Date.now() < deadline && !controller.baseItemsLoaded) {
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  return { line, column, loaded: !!controller.baseItemsLoaded, labels: rows(), groups: sections() };
};

const completeAtEndOf = async (needle) => {
  const line = lineContaining(needle);
  if (line < 0) return { line, loaded: false, labels: [], groups: [], reason: `no line contains ${needle}` };
  return completeAt(line, model.getLineMaxColumn(line));
};

// Prove the AA backend is the one answering before asserting anything about what it answers.
// Named-argument completion is produced only by AA — the K1 delegate produces none, which the Stage B
// differential measures (`arg#Vector3f-*`: K1 ✗, AA ✓). Without this gate these tests quietly grade
// whichever backend happens to be up: K1 honours a box's imports and offers nothing for an unresolved
// receiver, so BOTH assertions below pass on K1 no matter how broken AA is — exactly the
// can't-fail test we added these to replace. AA also needs its ~1 min session build after a cold
// sidecar, so this polls rather than sampling once.
const waitForAaBackend = async (budgetMs) => {
  const line = lineContaining("Vector3f(");
  if (line < 0) return { served: false, reason: "fixture has no Vector3f() gate line" };
  const column = model.getLineContent(line).indexOf("Vector3f(") + "Vector3f(".length + 1;
  const deadline = Date.now() + budgetMs;
  let last = null;
  while (Date.now() < deadline) {
    last = await completeAt(line, column);
    if (last.labels.some((label) => nameOf(label) === "x")) return { served: true, probe: last };
    await new Promise((resolve) => setTimeout(resolve, 2000));
  }
  return { served: false, probe: last, reason: "named-argument completion never appeared: AA is not serving (sidecar down, or still building its session) — refusing to grade the K1 fallback" };
};
"""

# The regression the human hit: `d.fl` on a type from the box's own imported package offered
# flatMap/flatten/flatShaded and never `flines`, at every prefix length up to 4. Nothing in the corpus
# or the probes covered a box-written import, so nothing saw it.
COMPLETION_OWN_IMPORT_JS = COMPLETION_SUGGEST_PRELUDE + r"""
const backend = await waitForAaBackend(90000);
if (!backend.served) return { ok: false, reason: backend.reason, backend };

const ext = await completeAtEndOf("c.fl");
const member = await completeAtEndOf("c.sign");
const has = (result, want) => result.labels.some((label) => nameOf(label) === want);

const result = {
  ok: false,
  backend: { served: true },
  extension: ext,
  member: member,
};
if (!ext.loaded || !member.loaded) {
  result.reason = "completion never settled (baseItemsLoaded stayed false) — backend down or wedged";
  return result;
}
if (!has(ext, "flines")) {
  result.reason = `extension from the box's own import absent: saw [${ext.labels.join(", ")}]`;
  return result;
}
if (!has(member, "signature")) {
  result.reason = `member of the box's own imported type absent: saw [${member.labels.join(", ")}]`;
  return result;
}
result.ok = true;
return result;
"""

# The other half, and the one that actually withheld the right answer: an unresolved receiver has to
# yield NOTHING so KI2 falls through to K1. When the AA backend answered it with every prefix-matching
# extension in its index (an error type is a subtype of everything, so they all "applied"), the
# non-empty result told KI2 that AA had served the request and the fallback never ran.
COMPLETION_UNRESOLVED_JS = COMPLETION_SUGGEST_PRELUDE + r"""
const backend = await waitForAaBackend(90000);
if (!backend.served) return { ok: false, reason: backend.reason, backend };

const probe = await completeAtEndOf("c.fl");
const leaked = probe.labels.filter((label) => /^flat/.test(nameOf(label)));
const result = { ok: false, backend: { served: true }, probe, leaked };
if (!probe.loaded) {
  result.reason = "completion never settled (baseItemsLoaded stayed false) — backend down or wedged";
  return result;
}
if (leaked.length) {
  result.reason = `unresolved receiver offered stdlib extensions: [${leaked.join(", ")}]`;
  return result;
}
result.ok = true;
return result;
"""


# Completion in a Kotlin/JS box: a child of a `mainLanguage = kotlinjs` box, the way the RemoteAR
# starting point is built (dev_docs/agents/transcripts/remotear_start.yaml). Its completion is a
# different path from a JVM box's: KotlinJsExecution.complete asks the AA sidecar with the analysis
# classpath narrowed to the Kotlin stdlib and `jsTarget` set, retrying while the sidecar builds that
# stdlib-only session.
#
# `p.sp` is the box's own type, which only resolves if the box's code reached the backend. `words.s` is
# what tells this path from a JVM box's: on a List, the JVM path offers `stream`/`spliterator`, and the
# Kotlin/JS path must not, because the head the code runs in has no JVM.
COMPLETION_KOTLINJS_SNIPPET = """\
data class Particle(val x: Double, val y: Double) {
    fun speed() = 0.0
}
val p = Particle(1.0, 2.0)
p.sp
val words = listOf("a", "b")
words.s
"""

# The completion handler runs on the Netty event-loop thread that serves this page's websocket, and the
# server dispatches every message on that socket from that one thread. So while a completion is in
# flight, this pings a handler that does no work of its own on the same socket and records the slowest
# round trip. A handler that blocks the thread (up to four sidecar round trips and three 300 ms retry
# sleeps on a cold session) holds every ping back with it; a blocked loop also starves the websocket's
# keepalive pongs, and that is what the backdoor reports as "1011 keepalive ping timeout".
COMPLETION_KOTLINJS_MAX_PING_MS = 500

COMPLETION_KOTLINJS_JS = COMPLETION_SUGGEST_PRELUDE + r"""
const MAX_PING_MS = __MAX_PING_MS__;
const languageDeadline = Date.now() + 10000;
while (Date.now() < languageDeadline && model.getLanguageId() !== "kotlinjs") {
  await new Promise((resolve) => setTimeout(resolve, 100));
}
if (model.getLanguageId() !== "kotlinjs") {
  return { ok: false, reason: `editor language is ${model.getLanguageId()}, not kotlinjs: the box never became a Kotlin/JS box` };
}

const { sendWithReply } = await import("./afield.mjs");
let pingSeq = 0;
const ping = () => new Promise((resolve) => {
  const started = performance.now();
  const timer = setTimeout(() => resolve(Infinity), 15000);
  sendWithReply("get-all-layers", {}, `kotlinjs-completion-ping-${pingSeq++}`, () => {
    clearTimeout(timer);
    resolve(performance.now() - started);
    return "remove";
  });
});

// What the server answered, not what the popup made of it: rpc items only.
const rpcNames = () => (controller.rawItems || [])
  .filter((item) => item.source === "rpc")
  .map((item) => nameOf(item.insertText || item.label));

// open() sends the "complete" request before it first awaits, so every ping here queues behind it.
const pings = [];
const completeWhilePinging = async (needle) => {
  let settled = false;
  const completion = completeAtEndOf(needle).then((probe) => { settled = true; return probe; });
  while (!settled) pings.push(await ping());
  const probe = await completion;
  return { line: probe.line, loaded: probe.loaded, rpc: rpcNames() };
};

// The sidecar builds the stdlib-only session on first use and answers empty until then, so poll.
const deadline = Date.now() + 90000;
let own = null;
let attempts = 0;
while (Date.now() < deadline) {
  attempts += 1;
  own = await completeWhilePinging("p.sp");
  if (own.rpc.includes("speed")) break;
  await new Promise((resolve) => setTimeout(resolve, 1000));
}
const list = await completeWhilePinging("words.s");
const maxPingMs = Math.round(Math.max(0, ...pings));
const result = { ok: false, attempts, pingCount: pings.length, maxPingMs, own, list };

if (!own.loaded || !list.loaded) {
  result.reason = "completion never settled (baseItemsLoaded stayed false): the reply never came";
  return result;
}
if (maxPingMs > MAX_PING_MS) {
  result.reason = `a no-op round trip on the same socket took ${maxPingMs} ms during a Kotlin/JS ` +
    `completion (limit ${MAX_PING_MS} ms): the completion handler is holding the websocket's event loop`;
  return result;
}
if (!own.rpc.includes("speed")) {
  result.reason = `the box's own type never completed after ${attempts} attempts (is the sidecar serving?): ` +
    `rpc offered [${own.rpc.join(", ")}]`;
  return result;
}
if (!list.rpc.includes("size")) {
  result.reason = `List completion came back without size: rpc offered [${list.rpc.join(", ")}]`;
  return result;
}
const jvmOnly = list.rpc.filter((name) => name === "stream" || name === "spliterator");
if (jvmOnly.length) {
  result.reason = `List completion offered JVM-only members [${jvmOnly.join(", ")}]: this was not the Kotlin/JS path`;
  return result;
}
result.ok = true;
return result;
""".replace("__MAX_PING_MS__", str(COMPLETION_KOTLINJS_MAX_PING_MS))


# The live counterpart to the headless popup cover (afield.runtime.completion.FieldSuggestPresentationTest, wired into
# `check`; see dev_docs/completion_popup_cover.md). That one stages fieldSuggest.js under node against
# a canned server reply; this one asks the real editor, over a real payload, in a real browser — the
# only place the whole hop is on the hook, CSS and Monaco and transport included.
#
# What it watches: the group header a completion is filed under has to be the category's own spelling.
# `titleForCategory` lowercases its key and title-cases each word, so `Audio AI` rendered "Audio Ai"
# (hand-fixed in 9ba22de77 after a human noticed) and `ALife` rendered "Alife" (found by the headless
# guard on 2026-08-06). Both are checked here by name, because both have actually happened.
#
# `lenia*` is the ALife group's whole public surface at that prefix and needs no import; `fieldAudio*`
# needs the audioai import, since nothing in that package is in the REPL intro — without it the popup
# correctly offers nothing, which would make the assertion vacuous. (Measured, not assumed: the first
# run of this fixture without the import came back with zero labels and zero groups.)
#
# No AA gate, deliberately: a candidate's category is attached server-side by
# KotlinCompletionSupport.classifyMetadata whichever engine produced the candidate, so this is about
# presentation and grades K1 and AA alike. The `loaded` and non-empty checks are what keep it honest.
COMPLETION_CATEGORY_HEADERS_SNIPPET = """\
import afield.audio.ai.*
lenia
fieldAudio
"""

COMPLETION_CATEGORY_HEADERS_JS = COMPLETION_SUGGEST_PRELUDE + r"""
const alife = await completeAtEndOf("lenia");
const audio = await completeAtEndOf("fieldAudio");
const result = { ok: false, alife, audio };

const check = (probe, prefix, expected, mangled) => {
  if (!probe.loaded) return `${prefix}: completion never settled (baseItemsLoaded stayed false)`;
  if (probe.labels.length === 0) {
    return `${prefix}: no completions at all, so the header assertion would be vacuous`;
  }
  if (probe.groups.includes(mangled)) {
    return `${prefix}: group header rendered "${mangled}" — titleForCategory lost the ` +
      `"${expected}" spelling (see its \`known\` map in fieldSuggest.js)`;
  }
  if (!probe.groups.includes(expected)) {
    return `${prefix}: expected a "${expected}" group header, saw [${probe.groups.join(", ")}]`;
  }
  return null;
};

const reason =
  check(alife, "lenia", "ALife", "Alife") ||
  check(audio, "fieldAudio", "Audio AI", "Audio Ai");
if (reason) {
  result.reason = reason;
  return result;
}
result.ok = true;
return result;
"""


def write_generated_file(relative: str, text: str) -> Path:
    path = GENERATED_ROOT / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text.rstrip() + "\n", encoding="utf-8")
    return path


MONACO_PROPERTY_NAMES_SOURCE = REPO_ROOT / "src/jsMain/kotlin/afield/app/editor/BootstrapMonacoInit.kt"


def monaco_property_names() -> list[str]:
    """`monacoPropertyNames` from the frontend source, which registers one Edit action per name.

    monaco-context-menu-actions used to carry its own copy of this list. The copy missed "msl"
    and then "rectSL", and each time the regression failed with one more action handle than ids,
    which reads like a duplicated registration but was only a stale list.
    """
    text = MONACO_PROPERTY_NAMES_SOURCE.read_text(encoding="utf-8")
    match = re.search(r"\bval monacoPropertyNames = arrayOf\((.*?)\)", text, re.S)
    names = re.findall(r'"([^"\\]+)"', match.group(1)) if match else []
    if not names:
        raise RuntimeError(f"no `val monacoPropertyNames = arrayOf(...)` in {MONACO_PROPERTY_NAMES_SOURCE}")
    return names


def monaco_context_menu_actions_js() -> str:
    placeholder = "__MONACO_PROPERTY_NAMES__"
    if MONACO_CONTEXT_MENU_ACTIONS_JS.count(placeholder) != 1:
        raise RuntimeError(f"MONACO_CONTEXT_MENU_ACTIONS_JS must contain {placeholder} exactly once")
    return MONACO_CONTEXT_MENU_ACTIONS_JS.replace(placeholder, json.dumps(monaco_property_names()))


def prepare_generated_files() -> dict[str, Path]:
    return {
        "profile_vector_reuse": write_generated_file(
            "profile-vector-reuse.kt",
            (REPO_ROOT / "public/docs/assets/agent_transcripts/profiling_timeline/profile_vectors_code_.kt")
            .read_text(encoding="utf-8").replace("val reuse = false", "val reuse = true")
            .replace("loop {", 'loop {\n    if (frameNumber == 0) println("PROFILE_REUSE_READY")'),
        ),
        "completion_own_import_snippet": write_generated_file("completion-own-import.kt", COMPLETION_OWN_IMPORT_SNIPPET),
        "completion_unresolved_snippet": write_generated_file("completion-unresolved.kt", COMPLETION_UNRESOLVED_SNIPPET),
        "completion_own_import_js": write_generated_file("completion-own-import.js", COMPLETION_OWN_IMPORT_JS),
        "completion_unresolved_js": write_generated_file("completion-unresolved.js", COMPLETION_UNRESOLVED_JS),
        "completion_kotlinjs_snippet": write_generated_file("completion-kotlinjs.kt", COMPLETION_KOTLINJS_SNIPPET),
        "completion_kotlinjs_js": write_generated_file("completion-kotlinjs.js", COMPLETION_KOTLINJS_JS),
        "completion_category_headers_snippet": write_generated_file(
            "completion-category-headers.kt", COMPLETION_CATEGORY_HEADERS_SNIPPET
        ),
        "completion_category_headers_js": write_generated_file(
            "completion-category-headers.js", COMPLETION_CATEGORY_HEADERS_JS
        ),
        "stack_marker_snippet": write_generated_file("stack-marker.kt", STACK_MARKER_SNIPPET),
        "editable_lines_snippet": write_generated_file("editable-lines.kt", EDITABLE_LINES_SNIPPET),
        "static_lines_snippet": write_generated_file("static-lines.kt", STATIC_LINES_SNIPPET),
        "show_plane_interactive_snippet": write_generated_file("show-plane-interactive.kt", SHOW_PLANE_INTERACTIVE_SNIPPET),
        "show_plane_interactive_js": write_generated_file("show-plane-interactive.js", SHOW_PLANE_INTERACTIVE_JS),
        "controller_control_group_snippet": write_generated_file("controller-control-group.kt", CONTROLLER_CONTROL_GROUP_SNIPPET),
        "controller_stack_auto_snippet": write_generated_file("controller-stack-auto.kt", CONTROLLER_STACK_AUTO_SNIPPET),
        "controller_stack_auto_js": write_generated_file("controller-stack-auto.js", CONTROLLER_STACK_AUTO_JS),
        "controller_live_output_snippet": write_generated_file("controller-live-output.kt", CONTROLLER_LIVE_OUTPUT_SNIPPET),
        "controller_live_output_js": write_generated_file("controller-live-output.js", CONTROLLER_LIVE_OUTPUT_JS),
        "selection_screenshot_snippet": write_generated_file("selection-screenshot.kt", SELECTION_SCREENSHOT_SNIPPET),
        "history_panel_snippet": write_generated_file("history-panel.kt", HISTORY_PANEL_SNIPPET),
        "macro_transcript_panel_snippet": write_generated_file("macro-transcript-panel.kt", MACRO_TRANSCRIPT_PANEL_SNIPPET),
        "macro_transcript_panel_macro": write_generated_file("macro-transcript-panel.yaml", MACRO_TRANSCRIPT_PANEL_MACRO),
        "macro_transcript_panel_slow_macro": write_generated_file("macro-transcript-panel-slow.yaml", MACRO_TRANSCRIPT_PANEL_SLOW_MACRO),
        "macro_transcript_panel_batch_macro": write_generated_file("macro-transcript-panel-batch.yaml", MACRO_TRANSCRIPT_PANEL_BATCH_MACRO),
        "inline_visualizers_snippet": write_generated_file("inline-visualizers.kt", INLINE_VISUALIZERS_SNIPPET),
        "editor_sync_initial_snippet": write_generated_file("editor-sync-initial.kt", EDITOR_SYNC_INITIAL_SNIPPET),
        "output_area_basics_snippet": write_generated_file("output-area-basics.kt", OUTPUT_AREA_BASICS_SNIPPET),
        "error_fix_import_snippet": write_generated_file("error-fix-import.kt", ERROR_FIX_IMPORT_SNIPPET),
        "error_fix_import_executes_js": write_generated_file("error-fix-import-executes.js", ERROR_FIX_IMPORT_EXECUTES_JS),
        "this_binding_js": write_generated_file("command-palette-this-binding.js", COMMAND_PALETTE_THIS_BINDING_JS),
        "monaco_context_menu_actions_js": write_generated_file("monaco-context-menu-actions.js", monaco_context_menu_actions_js()),
        "palette_smoke_sweep_js": write_generated_file("command-palette-smoke-sweep.js", COMMAND_PALETTE_SMOKE_SWEEP_JS),
        "editor_open_edit_sync_js": write_generated_file("editor-open-edit-sync.js", EDITOR_OPEN_EDIT_SYNC_JS),
        "insert_stack_marker_js": write_generated_file("insert-stack-marker.js", INSERT_STACK_MARKER_JS),
        "output_area_basics_js": write_generated_file("output-area-basics.js", OUTPUT_AREA_BASICS_JS),
        "h2_panel_sizing_snippet": write_generated_file("h2-panel-sizing.kt", H2_PANEL_SIZING_SNIPPET),
        "h2_panel_sizing_js": write_generated_file("h2-panel-sizing.js", H2_PANEL_SIZING_JS),
        "value_viewer_panel_sizing_snippet": write_generated_file("value-viewer-panel-sizing.kt", VALUE_VIEWER_PANEL_SIZING_SNIPPET),
        "value_viewer_panel_sizing_js": write_generated_file("value-viewer-panel-sizing.js", VALUE_VIEWER_PANEL_SIZING_JS),
        "viewer_panel_sizing_snippet": write_generated_file("viewer-panel-sizing.kt", VIEWER_PANEL_SIZING_SNIPPET),
        "viewer_panel_sizing_js": write_generated_file("viewer-panel-sizing.js", VIEWER_PANEL_SIZING_JS),
        "h2_domain_explorer_snippet": write_generated_file("h2-domain-explorer.kt", H2_DOMAIN_EXPLORER_SNIPPET),
        "h2_domain_explorer_js": write_generated_file("h2-domain-explorer.js", H2_DOMAIN_EXPLORER_JS),
        "keyframe_browser_discovery_snippet": write_generated_file(
            "keyframe-browser-discovery.kt", KEYFRAME_BROWSER_DISCOVERY_SNIPPET
        ),
        "keyframe_browser_discovery_js": write_generated_file(
            "keyframe-browser-discovery.js", KEYFRAME_BROWSER_DISCOVERY_JS
        ),
        "toast_restack_js": write_generated_file("toast-restack.js", TOAST_RESTACK_JS),
        "controllers_editable_lines_js": write_generated_file("controllers-editable-lines.js", CONTROLLERS_EDITABLE_LINES_JS),
        "controllers_static_lines_js": write_generated_file("controllers-static-lines.js", CONTROLLERS_STATIC_LINES_JS),
        "controllers_control_group_js": write_generated_file("controllers-control-group.js", CONTROLLERS_CONTROL_GROUP_JS),
        "controllers_mobile_workspace_js": write_generated_file("controllers-mobile-workspace.js", CONTROLLERS_MOBILE_WORKSPACE_JS),
        "selection_screenshot_backdoor_js": write_generated_file("selection-screenshot-backdoor.js", SELECTION_SCREENSHOT_BACKDOOR_JS),
        "selection_subtitle_box_js": write_generated_file("selection-subtitle-box.js", SELECTION_SUBTITLE_BOX_JS),
        "language_selection_customization_js": write_generated_file("language-selection-customization.js", LANGUAGE_SELECTION_CUSTOMIZATION_JS),
        "language_selection_box_js": write_generated_file("language-selection-box.js", LANGUAGE_SELECTION_BOX_JS),
        "history_panel_open_js": write_generated_file("history-panel-open.js", HISTORY_PANEL_OPEN_JS),
        "history_panel_close_js": write_generated_file("history-panel-close.js", HISTORY_PANEL_CLOSE_JS),
        "visionos_shared_history_panel_js": write_generated_file("visionos-shared-history-panel.js", VISIONOS_SHARED_HISTORY_PANEL_JS),
        "macro_transcript_panel_js": write_generated_file("macro-transcript-panel.js", MACRO_TRANSCRIPT_PANEL_JS),
        "macro_recorder_roundtrip_js": write_generated_file("macro-recorder-roundtrip.js", MACRO_RECORDER_ROUNDTRIP_JS),
        "inline_visualizers_js": write_generated_file("inline-visualizers.js", INLINE_VISUALIZERS_JS),
        "focus_keyboard_contract_js": write_generated_file("focus-keyboard-contract.js", FOCUS_KEYBOARD_CONTRACT_JS),
        "focus_keyboard_setup_js": write_generated_file("focus-keyboard-setup.js", FOCUS_KEYBOARD_SETUP_JS),
        "focus_keyboard_active_js": write_generated_file("focus-keyboard-active.js", FOCUS_KEYBOARD_ACTIVE_JS),
        "focus_keyboard_escape_assert_js": write_generated_file("focus-keyboard-escape-assert.js", FOCUS_KEYBOARD_ESCAPE_ASSERT_JS),
        "focus_keyboard_enter_setup_js": write_generated_file("focus-keyboard-enter-setup.js", FOCUS_KEYBOARD_ENTER_SETUP_JS),
        "focus_keyboard_enter_assert_js": write_generated_file("focus-keyboard-enter-assert.js", FOCUS_KEYBOARD_ENTER_ASSERT_JS),
        "remote_ar_navigate_js": write_generated_file("remote-ar-navigate.js", REMOTE_AR_NAVIGATE_JS),
        "remote_ar_assert_js": write_generated_file("remote-ar-assert.js", REMOTE_AR_ASSERT_JS),
        "remote_ar_single_error_js": write_generated_file("remote-ar-single-error.js", REMOTE_AR_SINGLE_ERROR_JS),
        "remote_ar_embed_assert_js": write_generated_file("remote-ar-embed-assert.js", REMOTE_AR_EMBED_ASSERT_JS),
    }


SLIDE_EDITOR_SHOT = ["--uid", "@slide_target", "--with-editor", "--preserve-selection", "--no-pan"]


def tests(files: dict[str, Path], *, port: int, timeout: float) -> list[UiRegression]:
    pw_timeout = str(max(timeout, PLAYWRIGHT_TIMEOUT))
    timeout_text = str(timeout)
    return [
        UiRegression(
            id="llms-page",
            description="The LLMs page offers each use registrations of its kind, its form shows each kind's fields, and Welcome shows the registry's pickers in place of the old provider form; nothing is saved.",
            commands=[
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/llms-page.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-idle-rendering",
            description="Static geometry sleeps and redraws for visibility, lighting, section, insertion, camera and resize.",
            commands=[
                "new-box --name IdleRenderingRegression",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/three-idle-rendering.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-idle-rendering.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-idle-animation",
            description="Incoming geometry continues redrawing through the event-driven viewer scheduler.",
            commands=[
                "new-box --name IdleRenderingRegression",
                shell_join(["launch", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/three-idle-animation.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-idle-animation.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-context-budget",
            description="Twenty three.js views: every view on screen draws, views off screen give their WebGL contexts back, and a pan restores the ones it reaches.",
            commands=[
                "new-box --name ContextBudgetRegression",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/three-context-budget.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-context-budget.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="kotlin-line-notes",
            description="A Kotlin box's run leaves a line note on each top-level val or var, with its value.",
            commands=[
                "new-box --name KotlinLineNotes",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/kotlin-line-notes.kt")]),
                "new-box --name KotlinLineNotesCheck",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/kotlin-line-notes-check.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/kotlin-line-notes.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="stacksl-slot-colour",
            description="A string assigned to a box's stack.auto slot is coloured as StackSL without a #stacksl header, and stays coloured while it is edited.",
            commands=[
                "new-box --name StackSLSlotColour",
                shell_join(["set", "@last", "fragment", "--file", str(TOOLS_ROOT / "ui_regressions/stacksl-slot-colour.glsl")]),
                shell_join(["set", "@last", "code", "--file", str(TOOLS_ROOT / "ui_regressions/stacksl-slot-colour.kt")]),
                "editor-open @last --property code",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/stacksl-slot-colour.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-editor", "@last", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="control-hover-help",
            description="Optional control help renders safely in Field on hover and focus, including the VR page, without changing control interaction.",
            commands=[
                "new-box --name ControlHoverHelp",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/control-hover-help.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/control-hover-help.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="controls-vec2-keys",
            description="A vec2 pad takes focus, arrow keys nudge it a step per axis (shift x10), Backspace and double-click reset it, and its angle label agrees in sign with the readout.",
            commands=[
                "new-box --name ControlsVec2Keys",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/controls-vec2-keys.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/controls-vec2-keys.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="controls-vec2-fine",
            description="A shift-drag on a vec2 pad is relative and ten times finer, reaches the Kotlin callback, and a collapsed pad ignores a press.",
            commands=[
                "new-box --name ControlsVec2Fine",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/controls-vec2-fine.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/controls-vec2-fine.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="controls-slider-wheel-rerun",
            description="The wheel steps a focused slider (an unfocused one keeps the canvas scroll), and a drag survives the box re-rendering the slider mid-gesture.",
            commands=[
                "new-box --name ControlsSliderWheelRerun",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/controls-slider-wheel-rerun.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/controls-slider-wheel-rerun.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="controls-slider-label-spaces",
            description="A slider label split for a middle ellipsis keeps the space at the split: \"focal length\", not \"focallength\".",
            commands=[
                "new-box --name ControlsSliderLabelSpaces",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/controls-slider-label-spaces.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/controls-slider-label-spaces.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="output-panel-mode-switch",
            description="HTML that replaces a lines viewer in the same channel sizes the panel to itself instead of keeping the viewer's pinned height.",
            commands=[
                "new-box --name OutputPanelModeSwitch",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/output-panel-mode-switch.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/output-panel-mode-switch.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="keyframe-linked-simplify",
            description="The keyframe editor's Simplify slider simplifies lanes that share key times to the same times, and leaves other lanes alone.",
            commands=[
                "new-box --name KeyframeLinkedSimplify",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/keyframe-linked-simplify.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/keyframe-linked-simplify.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="orca-io",
            description="ORCA runs in a box output; its notes, UDP, OSC and CC reach Kotlin, a Kotlin write reaches its grid and the document, a re-run reopens that grid, and the AI tools read and write it.",
            commands=[
                "new-box --name OrcaRegression",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/orca-io.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/orca-io.js"), "--timeout", pw_timeout]),
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/orca-reopen.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/orca-reopen.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-tools",
            description="Optional viewer tools load from Field, restore state and dispose without an idle loop.",
            commands=[
                "new-box --name GlbRegression",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/three-tools.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-tools.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-glb",
            description="Export portable GLB with current visibility, transforms, sections and X-ray materials.",
            commands=[
                "new-box --name GlbRegression",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/three-xray.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-glb.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-parts",
            description="Parts hierarchy, companion buffers, tri-state groups and reversible Shift solo.",
            commands=[
                "new-box --name PartsRegression",
                shell_join(["run", "@last", "--file", str(REPO_ROOT / "tools/ui_regressions/three-parts.kt")]),
                shell_join(["page-eval", "--body", "--file", str(REPO_ROOT / "tools/ui_regressions/three-parts.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-part-identity",
            description="Part ids, layer paths and metadata reach the viewer; hidden and selected parts survive a redraw by id; per-panel part styles.",
            commands=[
                "new-box --name PartIdentity",
                shell_join(["run", "@last", "--file", str(REPO_ROOT / "tools/ui_regressions/three-part-identity.kt")]),
                shell_join(["page-eval", "--body", "--file", str(REPO_ROOT / "tools/ui_regressions/three-part-identity.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="lines-handles",
            description="Named drag handles on a lines drawing: a press on two nearly coincident handles takes the higher priority one, and a drag by name always takes the named one, at the exact value.",
            commands=[
                "new-box --name LinesHandles",
                shell_join(["run", "@last", "--file", str(REPO_ROOT / "tools/ui_regressions/lines-handles.kt")]),
                shell_join(["page-eval", "--body", "--file", str(REPO_ROOT / "tools/ui_regressions/lines-handles.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="lines-real-click",
            description="A real mouse click on a clickable lines drawing reaches the line's onClick; a press that moves pans instead, and its release clicks nothing.",
            commands=[
                "new-box --name LinesRealClick",
                shell_join(["run", "@last", "--file", str(REPO_ROOT / "tools/ui_regressions/lines-real-click.kt")]),
                shell_join(["macro", "write", "lines_real_click", "--file", str(TOOLS_ROOT / "ui_regressions/lines-real-click.yaml")]),
                "macro run lines_real_click",
                shell_join(["page-eval", "--body", "return window.__linesRealClick;", "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="treemap-real-mouse",
            description="A real mouse click on a treemap cell selects it through the WebGL viewer's socket; a press that moves pans the camera instead, and its release selects nothing.",
            commands=[
                "new-box --name TreemapRealMouse",
                shell_join(["run", "@last", "--file", str(REPO_ROOT / "tools/ui_regressions/treemap-real-mouse.kt")]),
                shell_join(["screenshot-box", "@last", "/dev/null", "--timeout", pw_timeout]),
                shell_join(["macro", "write", "treemap_real_mouse", "--file", str(TOOLS_ROOT / "ui_regressions/treemap-real-mouse.yaml")]),
                "macro run treemap_real_mouse",
                shell_join(["page-eval", "--body", "return window.__treemapRealMouse;", "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-drag-bench",
            description="A datum drag on a 200-part scene (3 parts reshaped, 5 moved, per step) redraws within 50 ms median, end to end.",
            commands=[
                "new-box --name DragBench",
                shell_join(["run", "@last", "--file", str(REPO_ROOT / "tools/ui_regressions/three-drag-bench.kt")]),
                shell_join(["page-eval", "--body", "--file", str(REPO_ROOT / "tools/ui_regressions/three-drag-bench.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-motion",
            description="Declared motions play on the standard viewer's timeline: scrub, play, rest, tints and tracks from per-step values, kept across a redraw.",
            commands=[
                "new-box --name Motion",
                shell_join(["run", "@last", "--file", str(REPO_ROOT / "tools/ui_regressions/three-motion.kt")]),
                shell_join(["page-eval", "--body", "--file", str(REPO_ROOT / "tools/ui_regressions/three-motion.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-figure-mode",
            description="A three viewer moved into a presentation figure's host drops its grey background and HUD; on the canvas it keeps both.",
            commands=[
                "new-box --name FigureModeRegression",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/three-figure-mode.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-figure-mode.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-xray",
            description="X-ray renders hidden geometry while preserving nearest-surface picks, saved evidence and idle rendering.",
            commands=[
                "new-box --name XrayRegression",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/three-xray.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-xray.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-camera-link",
            description="Opt-in camera links align model space across origins, axes and units while leaving display and notes independent.",
            commands=[
                "new-box --name LinkedCameraRegression",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/three-camera-link.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-camera-link.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-mixed-review",
            description="Moving ordinary geometry beside canonical parts invalidates notes while preserving the view.",
            commands=[
                "new-box --name MixedReviewRegression",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/three-mixed-review.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-mixed-review.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-sheet-review",
            description="Pick and Save note on a Three.js contact sheet use the panel under the pointer, record it, and restore it.",
            commands=[
                "new-box --name SheetReviewRegression",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/three-sheet-review.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-sheet-review.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="three-feature-review",
            description="Pick ordinary mesh faces, FLine strokes and points without construction-specific metadata.",
            commands=[
                "new-box --name FeatureReviewRegression --alias feature_fixture",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/three-feature-review.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-feature-review.js"), "--timeout", pw_timeout]),
                "new-box --name FeatureReviewGesture --x 1200 --y 1200",
                shell_join(["run", "@last", "--value", "afield.examples.ThreeFeatureReviewWorkout.checkGestures()", "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/three-feature-delivery.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@feature_fixture", "{screenshot}", "--padding", "16", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="delete-box-editor-scope",
            description="Ctrl+Backspace deletes a Monaco word without deleting the box; the canvas shortcut still works.",
            commands=[
                "new-box --name DeleteScopeRegression",
                'set @last code "alpha beta"',
                "editor-open @last --property code",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/delete-box-editor-setup.js")]),
                "input-key press Control+Backspace",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/delete-box-editor-check.js")]),
                "input-key press Control+Backspace",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/delete-box-canvas-check.js")]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}"]),
        ),
        UiRegression(
            id="keybinding-two-key-chords",
            description="Two-key chords on the canvas and in the editor: hint while waiting, a bound first key fires only after the 1 s timeout, Escape cancels.",
            commands=[
                "new-box --name ChordRegression",
                shell_join(["set", "@last", "code", "println(1)"]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/keybinding-chords-setup.js"), "--timeout", pw_timeout]),
                "input-key press Control+k",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/keybinding-chords-check.js"), "--timeout", pw_timeout]),
                "input-key press Control+j",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/keybinding-chords-check.js"), "--timeout", pw_timeout]),
                "input-key press Control+k",
                "sleep 1.4",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/keybinding-chords-check.js"), "--timeout", pw_timeout]),
                "input-key press Control+k",
                "input-key press Escape",
                "sleep 1.4",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/keybinding-chords-check.js"), "--timeout", pw_timeout]),
                "input-key press Control+k",
                "input-key press x",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/keybinding-chords-check.js"), "--timeout", pw_timeout]),
                "input-key press Control+j",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/keybinding-chords-check.js"), "--timeout", pw_timeout]),
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "window.globalEditor.focus(); window.globalEditor.setPosition({ lineNumber: 1, column: 1 }); await new Promise(r => setTimeout(r, 200)); if (!document.activeElement.closest('.monaco-editor')) throw new Error('the editor did not take focus'); return { ok: true };", "--timeout", pw_timeout]),
                "input-key press Control+k",
                "input-key press Control+j",
                "sleep 0.3",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/keybinding-chords-check.js"), "--timeout", pw_timeout]),
                "input-key press Control+k",
                "sleep 1.4",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/keybinding-chords-check.js"), "--timeout", pw_timeout]),
            ],
            # The hint is asserted from the DOM at the first checkpoint (shown, reading "Cmd+K …");
            # a window capture takes longer than the 1 s wait, so it cannot be relied on to show it.
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="command-palette-action-this-binding",
            description="Field command palette calls Monaco editor actions with their original this binding.",
            commands=[
                "new-box --name CommandPaletteBindingRegression",
                shell_join(["set", "@last", "code", "println(1)"]),
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["this_binding_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="command-palette-canvas-chat",
            description="Opening the command palette from the canvas with one box selected offers AI Chat on the first open, and opens the chat.",
            commands=[
                "new-box --name PaletteCanvasChat",
                shell_join(["set", "@last", "code", "println(\"palette chat\")"]),
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/command-palette-canvas-chat.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="command-palette-smoke-sweep",
            description="Field command palette runs document, property, and editor command categories without console errors.",
            commands=[
                "new-box --name PaletteSmokeSeed",
                shell_join(["set", "@last", "code", "println(\"palette smoke\")"]),
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["palette_smoke_sweep_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="monaco-context-menu-actions",
            description="Monaco context menu shows one copy of each Field editor action after repeated editor refreshes.",
            commands=[
                "new-box --name MonacoContextMenuRegression",
                shell_join(["set", "@last", "code", "println(\"context menu regression\")"]),
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "const ed = window.globalEditor; if (!ed) return { ok: false, reason: 'globalEditor missing' }; for (let i = 0; i < 5; i++) { if (typeof window.selectionContextChanged === 'function') window.selectionContextChanged(); await new Promise(resolve => setTimeout(resolve, 80)); } ed.focus(); ed.setPosition({ lineNumber: 1, column: 1 }); return { ok: true };", "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(files["monaco_context_menu_actions_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="println-adjacent-lines",
            description="println on adjacent lines gives each line its own output panel under that line, a second run reuses them rather than stacking more, and print lines keep their inline chips.",
            commands=[
                "new-box --name PrintlnAdjacentLines",
                shell_join(["set", "@last", "code", "--file", str(TOOLS_ROOT / "ui_regressions/println-adjacent-lines.kt")]),
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["run", "@last", "--timeout", timeout_text]),
                "sleep 0.5",
                shell_join(["run", "@last", "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/println-adjacent-lines.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-editor", "@last", "{screenshot}", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="println-moved-lines",
            description="After a box is rewritten and run again, println output sits under the lines that print now, no panel from the previous run remains, and a panel stays under its line when a line is typed above it and it resizes.",
            commands=[
                "new-box --name PrintlnMovedLines",
                shell_join(["set", "@last", "code", "--file", str(TOOLS_ROOT / "ui_regressions/println-moved-lines-before.kt")]),
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["run", "@last", "--timeout", timeout_text]),
                "sleep 0.5",
                shell_join(["set", "@last", "code", "--file", str(TOOLS_ROOT / "ui_regressions/println-moved-lines.kt")]),
                "sleep 0.5",
                shell_join(["run", "@last", "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/println-moved-lines.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-editor", "@last", "{screenshot}", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="editor-open-edit-sync",
            description="Monaco edits sync to the selected box and survive property switches.",
            commands=[
                "new-box --name EditorSyncRegression",
                shell_join(["set", "@last", "code", "--file", str(files["editor_sync_initial_snippet"])]),
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["editor_open_edit_sync_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="insert-stack-marker-command",
            description="Insert Stack Mark works from the Field command palette and returns focus to Monaco.",
            commands=[
                "new-box --name StackMarkerRegression",
                shell_join(["set", "@last", "code", "--file", str(files["stack_marker_snippet"])]),
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["insert_stack_marker_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="output-area-basics",
            description="display(...) creates and replaces output channel content, executes embedded scripts, and renders visible output.",
            commands=[
                "new-box --name OutputAreaBasicsRegression",
                shell_join(["run", "@last", "--file", str(files["output_area_basics_snippet"]), "--timeout", timeout_text]),
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["output_area_basics_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="h2-panel-sizing",
            description="A .h2 value explorer panel takes the width of the box it is under and leaves its iframe the full height it declared.",
            commands=[
                "new-box --name H2PanelSizingRegression --w 1040 --h 200",
                shell_join(["run", "@last", "--file", str(files["h2_panel_sizing_snippet"]), "--timeout", timeout_text]),
                "sleep 1.5",
                shell_join(["page-eval", "--body", "--file", str(files["h2_panel_sizing_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="value-viewer-panel-sizing",
            description="A value opened into the output area from a .h listing is a fill frame: its panel takes the box's width and the frame keeps its height.",
            commands=[
                "new-box --name ValueViewerPanelSizingRegression --w 1040 --h 200",
                shell_join(["run", "@last", "--file", str(files["value_viewer_panel_sizing_snippet"]), "--timeout", timeout_text]),
                "sleep 1.5",
                shell_join(["page-eval", "--body", "--file", str(files["value_viewer_panel_sizing_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="ai-chat-branches",
            description="An ordinary chat's Branches menu item draws its rewound branches, and Continue from here moves the chat to one and back.",
            commands=[
                "new-box --name ChatBranches --x 40 --y 40",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-branches.kt"), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-branches.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="state-tree-browser",
            description="Browse real AI4 branches and provider states; reference two states without sending, navigating or losing the draft.",
            commands=[
                "new-box --name StateHistoryRegression --x 40 --y 40",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/state-tree-browser.kt"), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/state-tree-browser.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="ai-run-controls",
            description="Real AI4 timing, Context and Recall controls; empty recall preserves drafts and controls fit a narrow panel without model requests.",
            commands=[
                "new-box --name RunControls --x 40 --y 40",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ai-run-controls.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="ai-chat-autocomplete",
            description="Composer completes before trailing whitespace, inserts at the caret, requests after cursor movement, and retries the latest draft without overlapping requests.",
            commands=[
                "new-box --name ChatAutocomplete --x 40 --y 40",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-autocomplete.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="ai-chat-persistence",
            description="Saved box chats return through real reloads with their dimensions, selected property and open/removed state, without stealing focus.",
            commands=[
                "new-box --name ChatPersistence --x 40 --y 40",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-persistence.kt"), "--timeout", timeout_text]),
                *[
                    command
                    for phase in range(5)
                    for command in (["sleep 1.5"] if phase else []) + [
                        shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-persistence.js"), "--timeout", pw_timeout])
                    ]
                ],
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="ai-chat-resize",
            description="Chat retains manual size, draft and reading position through streamed text and images, reopen and canvas zoom.",
            commands=[
                "new-box --name ChatResizeRegression --x 40 --y 40",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-resize.kt"), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-resize.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="chat-lens",
            description="The lens viewer draws a lens beside its chat with bands to the stretches it cites; a band into a folded round ends on the round's line, uncited blocks dim, pictures load from the chat's blobs.",
            commands=[
                "new-box --name ChatLensRegression --x 40 --y 40",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/chat-lens.kt"), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/chat-lens.js"), "--timeout", pw_timeout]),
            ],
            # screenshot-box measures the output area, which the viewer overflows; the window shows it.
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="viewer-panel-sizing",
            description="An embedded viewer panel reaches the size the viewer declares, instead of opening at the DEFAULT_W/DEFAULT_H constants. See dev_docs/OUTPUT_PANEL_SIZING.md.",
            commands=[
                "new-box --name ViewerPanelSizingRegression --w 620 --h 170",
                shell_join(["run", "@last", "--file", str(files["viewer_panel_sizing_snippet"]), "--timeout", timeout_text]),
                "sleep 2.0",
                shell_join(["page-eval", "--body", "--file", str(files["viewer_panel_sizing_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="output-panel-shrink",
            description="An auto-sized output panel follows its content down as well as up in height and width, sizes a capped scroller by its cap, measures width at a fresh panel's width so wrapped text does not creep, holds still while content alternates, ignores canvas zoom and stays within the window; a hand-sized panel keeps its size.",
            commands=[
                "new-box --name OutputPanelShrinkRegression --x 40 --y 40",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/output-panel-shrink.kt"), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/output-panel-shrink.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="web-url-suggestion-sizing",
            description="A narrow web panel keeps its viewport while address suggestions change, a page loads, and the user navigates back and forward.",
            commands=[
                "new-box --name WebUrlSuggestionSizing --x 40 --y 40",
                shell_join(["run", "@last", "--value", 'thisBox.web("about:blank", width = 220, height = 300)', "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/web-url-suggestion-sizing.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="study-build-failure-view",
            description="A failed StudyBuild card's \"Show where it fails\" opens the closed output panel of the box its failure names, without changing the selection or opening that box's code, and says so beside the link when the box is not in the document.",
            commands=[
                "new-box --name StudyBuildFailureViewRegression --x 40 --y 40",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/study-build-failure-view.kt"), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/study-build-failure-view.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="h2-domain-explorer",
            description="A .h2 on a plain domain object opens a real property table -- one row per property, with its declared type and value -- and not the one-cell toString() fallback a non-collection used to get.",
            commands=[
                "new-box --name H2DomainExplorerRegression --w 900 --h 260",
                shell_join(["run", "@last", "--file", str(files["h2_domain_explorer_snippet"]), "--timeout", timeout_text]),
                "sleep 1.5",
                shell_join(["page-eval", "--body", "--file", str(files["h2_domain_explorer_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="keyframe-browser-discovery",
            description=(
                "The keyframe browser says how many keys its pattern is hiding, does not report a .DS_Store as a "
                "problem, its \"show every key\" button widens a narrowed glob to all six keys in one click, and a "
                "saved slot the live scope no longer watches is struck through and named as one Apply would drop."
            ),
            commands=[
                "new-box --name KeyframeBrowserDiscoveryRegression --w 900 --h 420",
                shell_join(["run", "@last", "--file", str(files["keyframe_browser_discovery_snippet"]), "--timeout", timeout_text]),
                "sleep 2.0",
                shell_join(["page-eval", "--body", "--file", str(files["keyframe_browser_discovery_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "16", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="error-fix-import-executes",
            description="Applying an \"add import\" error fix executes the import in the box's engine, so re-running just the line that failed now compiles.",
            commands=[
                "new-box --name ErrorFixImportRegression",
                "editor-open @last --property code",
                "sleep 0.5",
                # `--no-fail-on-error` because this box is SUPPOSED to fail: the whole test is
                # about the error panel's "add import" fix. Since 2026-09-14 `run` reports
                # `ok: false` for a box that errored, and field_backdoor.py's batch loop returns
                # at the first not-ok command -- so without this the page-eval below never runs
                # and the test fails as "missing page-eval assertion result".
                shell_join([
                    "run", "@last", "--file", str(files["error_fix_import_snippet"]),
                    "--timeout", timeout_text, "--no-fail-on-error",
                ]),
                "sleep 1.0",
                shell_join(["page-eval", "--body", "--file", str(files["error_fix_import_executes_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="remote-ar-head",
            description="The bundled RemoteJS template assigns a real Javascript runtime, then the vendored head boots, connects, self-tests, executes Javascript, and turns real iframe pointer movement into FLine geometry.",
            commands=[
                shell_join(["raw-send", "insert-template", json.dumps({"command": "insert", "value": ["remote"]})]),
                "sleep 0.5",
                "snapshot",
                shell_join(["page-eval", "--body", "--file", str(files["remote_ar_navigate_js"]), "--timeout", pw_timeout]),
                "sleep 2.0",
                shell_join(["run", "hello world", "--value", "document.documentElement.dataset.remoteExecution = 6 * 7; print(6 * 7)", "--timeout", timeout_text]),
                shell_join(["run", "A line in space", "--timeout", timeout_text]),
                "drag-box @last --dx 120 --dy 40 --steps 8",
                "sleep 0.25",
                shell_join(["page-eval", "--body", "--file", str(files["remote_ar_assert_js"]), "--timeout", pw_timeout]),
                shell_join(["editor-open", "hello world", "--property", "code"]),
                # `clearAFr ame()` is a deliberate syntax error -- the assertion below is that
                # exactly ONE line-1 error appears. `--no-fail-on-error` for the same reason as
                # error-fix-import-executes above: the verdict would abort the batch before the
                # page-eval that is the point of the test.
                shell_join([
                    "run", "hello world", "--value", "clearAFr ame()",
                    "--timeout", timeout_text, "--no-fail-on-error",
                ]),
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["remote_ar_single_error_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "hello world", "--with-editor", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="remote-ar-embed",
            description="Box.remoteAr() embeds the RemoteJS/WebXR head in a box output pane; the head boots, connects, and passes its in-browser self-test entirely inside the embedded iframe on the canvas.",
            commands=[
                "new-box --name RemoteArEmbedRegression --w 1000 --h 220",
                shell_join(["run", "@last", "--value", "remoteAr(debug = true, selfTest = true)", "--timeout", timeout_text]),
                "sleep 3.0",
                shell_join(["page-eval", "--body", "--file", str(files["remote_ar_embed_assert_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "18", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="toast-restack",
            description="Notification toasts flow horizontally, wrap, and clear the guide launcher.",
            commands=[
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["toast_restack_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--include-notifications", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="controllers-editable-lines-output",
            description="/controllers outputs render editable lines without resize/flicker feedback loops.",
            commands=[
                "new-box --name EditableLinesRegression",
                shell_join(["run", "@last", "--file", str(files["editable_lines_snippet"]), "--timeout", timeout_text]),
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["controllers_editable_lines_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="show-plane-interactive",
            description="Box.showPlane draws its titled card through the live lines viewer: it opens on the still, and pans, zooms and double-click-refits.",
            commands=[
                "new-box --name ShowPlaneRegression",
                shell_join(["run", "@last", "--file", str(files["show_plane_interactive_snippet"]), "--timeout", timeout_text]),
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["show_plane_interactive_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="controllers-static-lines-output",
            description="/controllers outputs render non-editable lines as an initialized, pannable SVG iframe.",
            commands=[
                "new-box --name StaticLinesRegression",
                shell_join(["run", "@last", "--file", str(files["static_lines_snippet"]), "--timeout", timeout_text]),
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["controllers_static_lines_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="controllers-stack-auto",
            description="Controllers retains the real StackSL numbers card alongside native controls, with working uniform-number and Reset callbacks and concise copy.",
            commands=[
                "new-box --name ControllerStackAutoRegression",
                shell_join(["run", "@last", "--file", str(files["controller_stack_auto_snippet"]), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(files["controller_stack_auto_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="relative-pointer",
            description="Trusted mouse gestures acquire pointer lock, accumulate slider/pan motion and release on mouse-up or Escape; quick clicks leave capture off.",
            commands=[
                "viewport 1000x700",
                "new-box --name RelativePointerFixture --x 100 --y 100",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/output-control-selection.kt"), "--timeout", timeout_text]),
                shell_join(["macro", "write", "relative_pointer", "--file", str(TOOLS_ROOT / "ui_regressions/relative-pointer.yaml")]),
                "macro run relative_pointer",
                shell_join(["page-eval", "--body", "return window.__relativePointerSmoke;", "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="open-anything-controls",
            description="Control labels and category prefixes find live widgets; previews stay read-only and current, and accepting opens/scrolls the panel and frames the control clear of the editor.",
            commands=[
                "viewport 1300x900",
                "new-box --name ControlSearchAnchor --alias control_anchor --x 40 --y 40",
                "set @last code 'println(\"anchor\")'",
                "new-box --name ControlSearchTarget --x 2200 --y 1600",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/open-anything-controls.kt"), "--timeout", timeout_text]),
                "new-box --name ControlSearchOther --x 4200 --y 1600",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/open-anything-controls.kt"), "--timeout", timeout_text]),
                "editor-open @control_anchor --property code",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/open-anything-controls.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="output-control-selection",
            description="Output text and SVG slider interactions retain the editor and selection, deliver callbacks and leave box frames fixed; clicking a box still selects it.",
            commands=[
                "new-box --name SelectionAnchor --alias selection_anchor --x 40 --y 40",
                "set @last code 'println(\"selection anchor\")'",
                "new-box --name OutputSelectionControls --x 400 --y 60",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/output-control-selection.kt"), "--timeout", timeout_text]),
                "editor-open @selection_anchor --property code",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/output-control-selection.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="controllers-live-output-scroll",
            description="Live controller outputs preserve page and iframe scrolling, keep unchanged controls and channels, and execute scripts without blank frames.",
            commands=[
                "new-box --name ControllerLiveOutputRegression",
                shell_join(["run", "@last", "--file", str(files["controller_live_output_snippet"]), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(files["controller_live_output_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="controllers-control-group",
            description="/controllers renders native controlGroup widgets on both controls and outputs pages.",
            commands=[
                "new-box --name ControllerControlsRegression",
                shell_join(["run", "@last", "--file", str(files["controller_control_group_snippet"]), "--timeout", timeout_text]),
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["controllers_control_group_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="controllers-mobile-workspace",
            description="/controllers provides phone-sized AI4 chat, Open Anything selection, and Monaco editing with compact keyboard-height layout.",
            commands=[
                "new-box --name MobileControllerRegression",
                shell_join(["set", "@last", "code", "println(\"mobile controller editor\")"]),
                "editor-open @last --property code",
                "sleep 0.75",
                shell_join(["page-eval", "--body", "--file", str(files["controllers_mobile_workspace_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="selection-screenshot-backdoor",
            description="Selection state and box/editor/window screenshots agree on the active target box.",
            commands=[
                "new-box --name ScreenshotBackdoorSource",
                shell_join(["set", "@last", "code", "println(\"selection screenshot source\")"]),
                "new-box --name ScreenshotBackdoorTarget",
                shell_join(["run", "@last", "--file", str(files["selection_screenshot_snippet"]), "--timeout", timeout_text]),
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["selection_screenshot_backdoor_js"]), "--timeout", pw_timeout]),
                shell_join(["screenshot-box", "@last", str(BUILD_ROOT / "scratch" / "selection-screenshot-backdoor-box.png"), "--padding", "16", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
                shell_join(["screenshot-editor", "@last", str(BUILD_ROOT / "scratch" / "selection-screenshot-backdoor-editor.png"), "--padding", "10", "--no-pan", "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="text-frames",
            description="Canvas Markdown editing, spellcheck, clipping, vertical growth, incoming edit conflicts and connected text frames.",
            commands=[
                "viewport 1200x900",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frames.js"), "--timeout", pw_timeout]),
                shell_join(["macro", "write", "text_frame_gestures", "--file", str(TOOLS_ROOT / "ui_regressions/text-frames-gestures.yaml")]),
                "macro run text_frame_gestures",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-caret.js"), "--timeout", pw_timeout]),
                shell_join(["macro", "write", "text_frame_caret", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-caret.yaml")]),
                "macro run text_frame_caret",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-caret-cleanup.js"), "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-reflow.js"), "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-connection-borders.js"), "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-focus.js"), "--timeout", pw_timeout]),
                shell_join(["macro", "write", "text_frame_focus", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-focus.yaml")]),
                "macro run text_frame_focus",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-focus-cleanup.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="text-frame-rich",
            description="Visual text-frame formatting and image paste preserve the underlying Markdown.",
            commands=[
                "viewport 1060x760",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-rich.js"), "--timeout", pw_timeout]),
                shell_join(["macro", "write", "text_frame_edit_marking", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-edit-marking.yaml")]),
                "macro run text_frame_edit_marking --timeout 90",
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="text-frame-linked-notes",
            description="Create a child note on selected formatted text, follow its passage through edits, and keep the note when the passage is deleted.",
            commands=[
                "viewport 1060x760",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-linked-notes.js"), "--timeout", pw_timeout]),
                shell_join(["macro", "write", "text_frame_linked_notes", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-linked-notes.yaml")]),
                "macro run text_frame_linked_notes --timeout 90",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-linked-notes-assert.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="text-frame-cut-passages",
            description="Cut and paste a passage with normal clipboard events, preserving its identity and moving its child edge across frames only once.",
            commands=[
                "viewport 1060x760",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-linked-notes.js"), "--timeout", pw_timeout]),
                shell_join(["macro", "write", "text_frame_linked_notes", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-linked-notes.yaml")]),
                "macro run text_frame_linked_notes --timeout 90",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-cut-passages.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="text-frame-transclusion",
            description="Paste a live passage reference and follow its text and stable ID through edits and cross-frame moves.",
            commands=[
                "viewport 1060x760",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-transclusion.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="ws-stall",
            description="An action that blocks its handler is reported in one toast; a connect, a delete and a stop sent after it go through, and the toast says when it is over.",
            commands=[
                "viewport 1100x700",
                *[f"new-box --name {name} --x {x} --y {y} --w 160 --h 60" for name, x, y in
                    [("Sketch", 80, 80), ("One", 320, 80), ("Two", 320, 260), ("Gone", 560, 80), ("Looper", 560, 260)]],
                shell_join(["run", "Sketch", "--file", str(TOOLS_ROOT / "ui_regressions/ws-stall.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ws-stall.js"), "--timeout", pw_timeout]),
                shell_join(["screenshot-window", str(BUILD_ROOT / "scratch" / "ws-stall-running.png"), "--include-notifications", "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ws-stall-over.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--include-notifications", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="regular-connections",
            description="Ordinary box connections retain curved routing while their minimum radius eases down near neighbouring boxes, without oversized loops.",
            commands=[
                "viewport 1060x760",
                shell_join(["macro", "write", "regular_connections", "--file", str(TOOLS_ROOT / "ui_regressions/regular-connections.yaml")]),
                "macro run regular_connections",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/regular-connections.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="text-frame-content",
            description="FileManager Markdown images and a box-installed backend marking menu with two nested levels and a real callback.",
            commands=[
                "viewport 1060x720",
                shell_join(["macro", "write", "text_frames_docs", "--file", str(REPO_ROOT / "dev_docs/agents/transcripts/docs_capture/text_frames.yaml")]),
                "macro run text_frames_docs",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-content.js"), "--timeout", pw_timeout]),
                shell_join(["macro", "write", "text_frame_backend_menu", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-backend-menu.yaml")]),
                "macro run text_frame_backend_menu",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/text-frame-content-assert.js"), "--timeout", pw_timeout]),
                shell_join(["macro", "write", "marking_output", "--file", str(TOOLS_ROOT / "ui_regressions/marking-output.yaml")]),
                "macro run marking_output",
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="graph-visibility",
            description="Nested marking menus and ancestor/descendant visibility across cycles and shared branches, with palette recovery.",
            commands=[
                "viewport 1200x900",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/graph-visibility.js"), "--timeout", pw_timeout]),
                shell_join(["macro", "write", "graph_visibility_menu", "--file", str(TOOLS_ROOT / "ui_regressions/graph-visibility-menu.yaml")]),
                *[command for _ in range(8) for command in [
                    "macro run graph_visibility_menu",
                    shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/graph-visibility-assert.js"), "--timeout", pw_timeout]),
                ]],
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/marking-submenus.js"), "--timeout", pw_timeout]),
                shell_join(["macro", "write", "marking_submenus", "--file", str(TOOLS_ROOT / "ui_regressions/marking-submenus.yaml")]),
                "macro run marking_submenus",
                shell_join(["macro", "write", "graph_visibility_preview", "--file", str(TOOLS_ROOT / "ui_regressions/graph-visibility-preview.yaml")]),
                "macro run graph_visibility_preview",
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="directory-proxy",
            description="Drop a real directory, select its context-proxy menu action, catalogue/search/read eligible files and observe a live disk edit without a model request.",
            commands=[
                "viewport 1200x850",
                "new-box --name DirectoryProxyFixture",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/directory-proxy.kt"), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/directory-proxy.js"), "--timeout", pw_timeout]),
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/directory-proxy.kt"), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/directory-proxy.js"), "--timeout", pw_timeout]),
                "editor-open ReferenceContext --property contents",
                "sleep 0.5",
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "ReferenceContext", "--with-editor", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="selection-highlight-file-proxy",
            description="Selected file-proxy boxes keep the visible selection ring on the box outline even with a subtitle, whose long path truncates in the middle.",
            commands=[
                "new-box --name SelectionSubtitleRegression --w 260 --h 110",
                shell_join(["set", "@last", "file_proxy_mode", "absolute"]),
                shell_join(["set", "@last", "file_proxy_path", "/private/tmp/selection-subtitle-regression/src/scenes/regression.txt"]),
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["selection_subtitle_box_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "24", "--no-open-outputs", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="selection-highlight-language-box",
            description="Selected non-Kotlin language boxes keep the normal selection border while showing the language label.",
            commands=[
                "new-box --name LanguageSelectionRegression --w 260 --h 110",
                shell_join(["set", "@last", "customization", "--file", str(files["language_selection_customization_js"])]),
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["language_selection_box_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "@last", "{screenshot}", "--padding", "24", "--no-open-outputs", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="profiling-demo",
            description="Replay the public profiling transcript twice, then verify its vector reuse edit reduces measured allocation.",
            document=f"ui-regression-profile-demo-{int(time.time())}",
            commands=[
                shell_join(["macro", "write", "profiling_timeline", "--file", str(REPO_ROOT / "dev_docs/agents/transcripts/profiling_timeline.yaml")]),
                "macro run profiling_timeline",
                "wait-output profile_capture --contains PROFILE_DEMO_READY",
                "macro run profiling_timeline",
                shell_join(["run", "profile_capture", "--file", str(TOOLS_ROOT / "ui_regressions/profile-vector-comparison.kt"), "--timeout", timeout_text]),
                shell_join(["launch", "profile_vectors", "--file", str(files["profile_vector_reuse"]), "--timeout", timeout_text]),
                "wait-output profile_vectors --contains PROFILE_REUSE_READY",
                shell_join(["run", "profile_capture", "--file", str(REPO_ROOT / "public/docs/assets/agent_transcripts/profiling_timeline/profile_capture_code_.kt"), "--timeout", timeout_text]),
                "sleep 3.4",
                "stop profile_vectors",
                shell_join(["run", "profile_capture", "--file", str(TOOLS_ROOT / "ui_regressions/profile-vector-comparison.kt"), "--timeout", timeout_text]),
                "wait-output profile_capture --contains PROFILE_REUSE_BYTES_PER_RESUME",
                shell_join(["page-eval", "--body", "window.showProfilingTimeline(); return {ok: typeof window.showProfilingTimeline === 'function'};", "--timeout", pw_timeout]),
                "sleep 0.6",
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="profiling-stacks",
            description="Real JFR CPU/allocation stacks and box gutter heatmaps that follow brushing and navigation, clear on edit/close, and coexist with history heatmaps.",
            document=f"ui-regression-profile-stacks-{int(time.time())}",
            commands=[
                "new-box --name ProfileStacks --alias profile_work --x 40 --y 40",
                shell_join(["launch", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/profile-stacks.kt"), "--timeout", timeout_text]),
                "wait-output @last --contains PROFILE_STACKS_READY",
                "new-box --name ProfileStacksTwin --x 300 --y 40",
                shell_join(["set", "@last", "code", "--file", str(TOOLS_ROOT / "ui_regressions/profile-stacks.kt")]),
                "editor-open @last --property code",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/profiling-stacks.js"), "--timeout", pw_timeout]),
                shell_join(["screenshot-editor", "@profile_work", str(BUILD_ROOT / "artifacts/profiling-stacks/gutter.png"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@profile_work", "--with-editor", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="document-guide",
            description="Read document Markdown and collected box notes, follow box/heading links, add a note, edit safely against disk revisions, and place a shared file proxy.",
            document=f"ui-regression-guide-{int(time.time())}",
            commands=[
                "new-box --name GuideTarget --alias guide_target --x 300 --y 100",
                shell_join(["set", "@last", "code", "// Movement recipe\nval pace = 2.0\nprintln(pace)"]),
                "new-box --name InlineNotes --x 300 --y 300",
                "new-box --name GuideFixture --x 40 --y 100",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/document-guide-notes-only.js"), "--timeout", pw_timeout]),
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/document-guide.kt"), "--timeout", timeout_text]),
                "wait-output @last --contains GUIDE_FIXTURE_READY",
                "editor-open @guide_target --property code",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/document-guide.js"), "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/markdown-links.js"), "--timeout", pw_timeout]),
                "new-box --name GuideGestures --x 40 --y 260",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/document-guide-gestures.kt"), "--timeout", timeout_text]),
                "wait-output @last --contains GUIDE_GESTURES_READY",
                shell_join(["macro", "write", "guide_capture", "--content", json.dumps({
                    "name": "guide_capture",
                    "operations": [{"drive": {"script": "ui.shot(" + json.dumps(str(BUILD_ROOT / "scratch/document-guide.png")) + ")"}}],
                })]),
            ],
            screenshot="macro run guide_capture",
        ),
        UiRegression(
            id="ai-chat-fence-renderers",
            description="AI4 chat renders registered fences, loads Mermaid and KaTeX math, and keeps source visible when a diagram or equation fails.",
            document=f"ui-regression-chat-fences-{int(time.time())}",
            commands=[
                "new-box --name FenceRenderers --x 40 --y 40",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-fence-renderers.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "FenceRenderers", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="ai-chat-scroll",
            description="The AI chat keeps a reader's place through re-renders of a transcript full of inline images, parked mid-history or at the bottom.",
            document=f"ui-regression-chat-scroll-{int(time.time())}",
            commands=[
                "new-box --name ChatScroll --x 40 --y 40",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-scroll.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "ChatScroll", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="ai-chat-incremental",
            description="A streaming AI4 reply arrives as changes to its end: the panel matches a full render, keeps every unchanged element after a 47 MB chat, and asks again when a change is missing.",
            document=f"ui-regression-chat-incremental-{int(time.time())}",
            commands=[
                "new-box --name ChatIncremental --x 40 --y 40",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-incremental.kt"), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-incremental.js"), "--timeout", pw_timeout]),
                shell_join(["run", "ChatIncremental", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-incremental-server.kt"), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-incremental-server.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "ChatIncremental", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="conversation-garden",
            description="Structured AI4 paragraph/selection replies, saved queue, root paths, tags and live code references leave the linear chat intact.",
            document=f"ui-regression-garden-{int(time.time())}",
            commands=[
                "new-box --name ConversationGarden --x 40 --y 40",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/conversation-garden.kt"), "--timeout", timeout_text]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/conversation-garden.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "ConversationGarden", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="ai-chat-rounds",
            description="A run of tool activity folds to one round line (calls, time, failures, families) that stays open once opened and shows a running turn's live status.",
            document=f"ui-regression-chat-rounds-{int(time.time())}",
            commands=[
                "new-box --name ChatRounds --x 40 --y 40",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/ai-chat-rounds.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-box", "ChatRounds", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="simulation-clock",
            description="Ordinary editor launch/stop/relaunch owns simulation children; frame budgets share the profiling brush.",
            document=f"ui-regression-simulation-{int(time.time())}",
            commands=[
                "new-box --name SimulationOwner --x 40 --y 40",
                shell_join(["set", "@last", "code", "--file", str(TOOLS_ROOT / "ui_regressions/simulation-clock.kt")]),
                "editor-open @last --property code",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/simulation-clock.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="canvas-camera",
            description="Wheel pan, middle-drag pan and pinch zoom move the boxes, the connection overlay and the drawing layer through one camera.",
            document=f"ui-regression-canvas-camera-{int(time.time())}",
            commands=[
                "new-box --name CameraAlpha --alias camera_alpha --x 200 --y 160",
                "new-box --name CameraBeta --alias camera_beta --x 520 --y 320",
                "connect @camera_alpha @camera_beta",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-camera.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="canvas-flight",
            description="A filmed canvas flight through three bookmarks has one frame per 1/fps, reaches each bookmark exactly where restoring it does, turns the three.js sheet at 8 degrees a second, and gives the sheet its camera back; a sheet whose panel opens mid-flight joins it there and turns from that moment.",
            document=f"ui-regression-canvas-flight-{int(time.time())}",
            commands=[
                "viewport 1280x720",
                "new-box --name FlightTitle --x 60 --y 60",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-flight-title.kt")]),
                "new-box --name FlightPlan --x 1000 --y 120",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-flight-plan.kt")]),
                "new-box --name FlightModel --x 360 --y 760",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-flight-model.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-flight-setup.js"), "--timeout", pw_timeout]),
                shell_join([
                    "canvas-flight", "overview", "plan", "close-ups", "--leg", "1.5", "--hold", "0.5", "--fps", "10",
                    "--size", "640x360", "--pixel-ratio", "0.5", "--expect-frames", "45",
                    "--record", str(BUILD_ROOT / "scratch" / "canvas-flight.mp4"),
                ]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-flight-check.js"), "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-flight-late-view.js"), "--timeout", pw_timeout]),
                "viewport default",
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="slideshow-annotation-zoom",
            description="A slideshow annotation starts on its note and ends on its target editor line after a pan and at canvas zoom 0.5 and 2.",
            document=f"ui-regression-slideshow-zoom-{int(time.time())}",
            commands=[
                "new-box --name SlideTarget --alias slide_target --x 160 --y 160",
                shell_join(["run", "@slide_target", "--file", str(TOOLS_ROOT / "ui_regressions/slideshow-annotation-target.kt")]),
                "new-box --name SlideHost --alias slide_host --x 160 --y 420",
                "connect @slide_host @slide_target",
                shell_join(["run", "@slide_host", "--file", str(TOOLS_ROOT / "ui_regressions/slideshow-annotation-zoom.kt")]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/slideshow-annotation-zoom.js"), "--timeout", pw_timeout]),
                shell_join(["screenshot-window", str(BUILD_ROOT / "scratch" / "slideshow-annotation-zoom-z0.5.png"), *SLIDE_EDITOR_SHOT, "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/slideshow-annotation-zoom.js"), "--timeout", pw_timeout]),
                shell_join(["screenshot-window", str(BUILD_ROOT / "scratch" / "slideshow-annotation-zoom-z1.png"), *SLIDE_EDITOR_SHOT, "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/slideshow-annotation-zoom.js"), "--timeout", pw_timeout]),
                shell_join(["screenshot-window", str(BUILD_ROOT / "scratch" / "slideshow-annotation-zoom-z2.png"), *SLIDE_EDITOR_SHOT, "--timeout", pw_timeout]),
            ],
            # A plain screenshot-window deselects, which closes the editor and hides the arrow.
            screenshot=shell_join(["screenshot-window", "{screenshot}", *SLIDE_EDITOR_SHOT, "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="canvas-split",
            description="A 2x2 canvas split keeps boxes in their quadrant's pane, links scroll by row and column, clamps each pane to its quadrant, draws connections between panes where the boxes are seen, persists and bookmarks, moves and removes dividers by their handles, splits from the corner grip, and unsplits cleanly.",
            document=f"ui-regression-canvas-split-{int(time.time())}",
            commands=[
                "new-box --name SplitA --alias split_a --x 100 --y 100",
                "new-box --name SplitB --x 500 --y 100",
                "new-box --name SplitC --x 100 --y 400",
                "new-box --name SplitD --alias split_d --x 500 --y 400",
                "new-box --name SplitFar --x 4000 --y 3500",
                "connect @split_a @split_d",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-split.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="canvas-split-3up",
            description="Two dividers per axis and unlinked panes: three columns in their own bands, a third divider refused, a middle band's flat-grey end, a 3x2 split with a dashed, independently scrolling corner, the palette thumbnail, and a clean unsplit.",
            document=f"ui-regression-canvas-split-3up-{int(time.time())}",
            commands=[
                "new-box --name TriQ0 --x 100 --y 60",
                "new-box --name TriQ1 --x 700 --y 60",
                "new-box --name TriQ2 --x 1300 --y 60",
                "new-box --name TriP0 --x 100 --y 300",
                "new-box --name TriP1 --x 700 --y 300",
                "new-box --name TriP2 --x 1300 --y 300",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-split-3up.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="canvas-split-drawing",
            description="On a split canvas the drawing layer has one Excalidraw per pane following that pane's camera; a mark drawn in a side pane lands under the pointer, reaches every mount and the server, and survives unsplitting.",
            document=f"ui-regression-canvas-split-drawing-{int(time.time())}",
            commands=[
                "new-box --name DrawA --x 100 --y 100",
                "new-box --name DrawD --x 500 --y 400",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-split-drawing.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="canvas-split-drag",
            description="On a split canvas, a box dragged across a divider is not clipped mid-drag and lands where it was dropped, in the other pane's camera.",
            document=f"ui-regression-canvas-split-drag-{int(time.time())}",
            commands=[
                "new-box --name DragA --alias drag_a --x 100 --y 200",
                "new-box --name DragFar --x 600 --y 200",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-split-drag-setup.js"), "--timeout", pw_timeout]),
                "drag-box @drag_a --dx 360 --dy 40 --hold",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-split-drag-mid.js"), "--timeout", pw_timeout]),
                "mouse-up",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/canvas-split-drag-check.js"), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="profiling-timeline",
            description="Record real box coroutines, brush CPU/allocation samples, navigate to code, and retain or replace a latched capture.",
            document=f"ui-regression-profile-{int(time.time())}",
            commands=[
                "new-box --name ProfileWork --x 40 --y 40",
                shell_join(["launch", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/profile-work.kt"), "--timeout", timeout_text]),
                "wait-output @last --contains PROFILE_WORK_READY",
                "new-box --name ProfileNeighbour --x 340 --y 40",
                shell_join(["launch", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/profile-neighbour.kt"), "--timeout", timeout_text]),
                "wait-output @last --contains PROFILE_NEIGHBOUR_READY",
                shell_join(["page-eval", "--body", "--file", str(TOOLS_ROOT / "ui_regressions/profiling-timeline.js"), "--timeout", pw_timeout]),
                "new-box --name ProfilePanelChecks --x 40 --y 180",
                shell_join(["run", "@last", "--file", str(TOOLS_ROOT / "ui_regressions/profile-panel-resize.kt"), "--timeout", timeout_text]),
                "wait-output @last --contains PROFILE_CORNERS_READY",
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="history-panel",
            description="Document history iframe loads versions, supports basic interactions, and closes back to the editor.",
            document=f"ui-regression-history-{int(time.time())}",
            commands=[
                "new-box --name HistoryPanelRegression",
                shell_join(["run", "@last", "--file", str(files["history_panel_snippet"]), "--timeout", timeout_text]),
                "editor-open @last --property code",
                "sleep 4.0",
                shell_join(["page-eval", "--body", "--file", str(files["history_panel_open_js"]), "--timeout", pw_timeout]),
                shell_join(["screenshot-window", str(BUILD_ROOT / "scratch" / "history-panel-history.png"), "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(files["history_panel_close_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--open-outputs", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="visionos-shared-history-panel",
            description="An editor-only dock routes the History panel to its paired no-editor canvas dock.",
            document=f"ui-regression-visionos-history-{int(time.time())}",
            commands=[
                "new-box --name VisionOSSharedHistoryRegression",
                shell_join(["run", "@last", "--file", str(files["history_panel_snippet"]), "--timeout", timeout_text]),
                "sleep 4.0",
                shell_join(["page-eval", "--body", "--file", str(files["visionos_shared_history_panel_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="macro-transcript-panel",
            description="Macro recorder panel renders transcript rows, selection controls, macro browser state, feedback, and close/reopen behavior.",
            document=f"ui-regression-macro-{int(time.time())}",
            commands=[
                "new-box --name MacroTranscriptRegression",
                shell_join(["transcript", "start", "--label", "ui-regression-start", "--timeout", timeout_text]),
                shell_join(["run", "@last", "--file", str(files["macro_transcript_panel_snippet"]), "--timeout", timeout_text]),
                shell_join(["macro", "write", "ui-regression-panel", "--file", str(files["macro_transcript_panel_macro"]), "--scope", "document", "--timeout", timeout_text]),
                shell_join(["macro", "write", "ui-regression-panel-slow", "--file", str(files["macro_transcript_panel_slow_macro"]), "--scope", "document", "--timeout", timeout_text]),
                shell_join(["macro", "write", "ui-regression-panel-batch", "--file", str(files["macro_transcript_panel_batch_macro"]), "--scope", "document", "--timeout", timeout_text]),
                shell_join(["macro", "run", "ui-regression-panel", "--scope", "document", "--timeout", timeout_text]),
                "editor-open @last --property code",
                "sleep 1.0",
                shell_join(["page-eval", "--body", "--file", str(files["macro_transcript_panel_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="macro-recorder-roundtrip",
            description="Macro Recorder (a FieldPanel) records canvas actions as create/connect/move, saves them, replays them as an offset copy that matches the originals, and steps one operation.",
            document=f"ui-regression-macro-roundtrip-{int(time.time())}",
            commands=[
                shell_join(["page-eval", "--body", "--file", str(files["macro_recorder_roundtrip_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="inline-visualizers-editor",
            description="Inline Monaco visualizers render histogram, history, stats, and piano-roll SVG view zones in the editor.",
            commands=[
                "new-box --name InlineVisualizersRegression",
                shell_join(["set", "@last", "code", "--file", str(files["inline_visualizers_snippet"])]),
                "editor-open @last --property code",
                shell_join(["launch", "@last", "--file", str(files["inline_visualizers_snippet"]), "--timeout", timeout_text]),
                "sleep 3.0",
                shell_join(["page-eval", "--body", "--file", str(files["inline_visualizers_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-editor", "@last", "{screenshot}", "--padding", "10", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="focus-keyboard-contract",
            description="Palette arrows, Escape, and Enter preserve expected active row, close, accept, and editor-focus behavior.",
            commands=[
                "new-box --name FocusKeyboardRegression",
                shell_join(["set", "@last", "code", "println(\"focus keyboard regression\")"]),
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["focus_keyboard_setup_js"]), "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "window.__uiFocusExpectedActiveIndex = 1; return { ok: true, expected: 1 };", "--timeout", pw_timeout]),
                "input-key press ArrowDown --selector .afield-palette-input --wait-ms 150",
                shell_join(["page-eval", "--body", "--file", str(files["focus_keyboard_active_js"]), "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "window.__uiFocusExpectedActiveIndex = 0; return { ok: true, expected: 0 };", "--timeout", pw_timeout]),
                "input-key press ArrowUp --selector .afield-palette-input --wait-ms 150",
                shell_join(["page-eval", "--body", "--file", str(files["focus_keyboard_active_js"]), "--timeout", pw_timeout]),
                "input-key press Escape --selector .afield-palette-input --wait-ms 250",
                shell_join(["page-eval", "--body", "--file", str(files["focus_keyboard_escape_assert_js"]), "--timeout", pw_timeout]),
                shell_join(["page-eval", "--body", "--file", str(files["focus_keyboard_enter_setup_js"]), "--timeout", pw_timeout]),
                "input-key press Enter --selector .afield-palette-input --wait-ms 250",
                shell_join(["page-eval", "--body", "--file", str(files["focus_keyboard_enter_assert_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="completion-box-own-import",
            description="The completion popup honours an import the box wrote for itself: a member and a top-level extension from that package are offered at a prefix that also matches stdlib names.",
            commands=[
                "new-box --name CompletionOwnImportRegression",
                shell_join(["set", "@last", "code", "--file", str(files["completion_own_import_snippet"])]),
                # Added while every regression in this file was failing `editor-open` with "editor
                # not synced yet". That turned out to be a broken Monarch grammar wedging the whole
                # Monaco bootstrap, not a --file read landing later than an inline one-liner, and no
                # sleep would ever have fixed it. Kept as a small margin, not as a diagnosis.
                "sleep 1.0",
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["completion_own_import_js"]), "--timeout", pw_timeout]),
            ],
            # The assertion leaves the popup open on purpose, so the capture frames the widget the
            # human photographed rather than a bare editor.
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="completion-category-headers",
            description="The completion popup files candidates under their category's own spelling: `ALife` and `Audio AI`, never \"Alife\" or \"Audio Ai\".",
            commands=[
                "new-box --name CompletionCategoryHeaderRegression",
                shell_join(["set", "@last", "code", "--file", str(files["completion_category_headers_snippet"])]),
                "sleep 1.0",
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["completion_category_headers_js"]), "--timeout", pw_timeout]),
            ],
            # Leaves the popup open, so the capture frames the group header itself.
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="completion-unresolved-receiver-no-junk",
            description="Completion on a receiver whose type cannot be resolved offers nothing, rather than every stdlib extension that happens to match the prefix.",
            commands=[
                "new-box --name CompletionUnresolvedRegression",
                shell_join(["set", "@last", "code", "--file", str(files["completion_unresolved_snippet"])]),
                # Added while every regression in this file was failing `editor-open` with "editor
                # not synced yet". That turned out to be a broken Monarch grammar wedging the whole
                # Monaco bootstrap, not a --file read landing later than an inline one-liner, and no
                # sleep would ever have fixed it. Kept as a small margin, not as a diagnosis.
                "sleep 1.0",
                "editor-open @last --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["completion_unresolved_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@last", "--with-editor", "--no-pan", "--preserve-selection", "--timeout", pw_timeout]),
        ),
        UiRegression(
            id="completion-kotlinjs-box",
            description="A Kotlin/JS box completes its own types and stdlib-without-the-JVM, and the websocket stays responsive while it does.",
            commands=[
                "new-box --name KotlinJsCompletionHost --alias kotlinjs_host --x 40 --y 40",
                "set @kotlinjs_host mainLanguage kotlinjs",
                "new-box --name KotlinJsCompletionRegression --alias kotlinjs_box --x 80 --y 200",
                # The connection is what makes the child a Kotlin/JS box (applyRuntimeToggle).
                "connect @kotlinjs_host @kotlinjs_box",
                shell_join(["set", "@kotlinjs_box", "code", "--file", str(files["completion_kotlinjs_snippet"])]),
                "sleep 1.0",
                "editor-open @kotlinjs_box --property code",
                "sleep 0.5",
                shell_join(["page-eval", "--body", "--file", str(files["completion_kotlinjs_js"]), "--timeout", pw_timeout]),
            ],
            screenshot=shell_join(["screenshot-window", "{screenshot}", "--uid", "@kotlinjs_box", "--with-editor", "--no-pan", "--preserve-selection", "--timeout", pw_timeout]),
        ),
    ]


def json_stream_loads(text: str, *, test_id: str) -> list[dict[str, Any]]:
    decoder = json.JSONDecoder()
    index = 0
    values: list[dict[str, Any]] = []
    while index < len(text):
        while index < len(text) and text[index].isspace():
            index += 1
        if index >= len(text):
            break
        value, index = decoder.raw_decode(text, index)
        if not isinstance(value, dict):
            raise UiRegressionError(f"{test_id}: backdoor returned non-object JSON")
        values.append(value)
    if not values:
        raise UiRegressionError(f"{test_id}: backdoor returned no JSON")
    return values


def backdoor_command(test: UiRegression, *, port: int, timeout: float, screenshot_path: Path) -> list[str]:
    command = [
        *backdoor_command_prefix(),
        str(BACKDOOR_PATH),
        "--json",
        "--port",
        str(port),
        "--timeout",
        str(timeout),
        "--with-playwright",
    ]
    if test.document:
        command.extend(["--document", test.document])
    for line in test.commands:
        command.extend(["--command", line])
    command.extend(["--command", test.screenshot.format(screenshot=str(screenshot_path))])
    return command


def page_eval_results(results: list[dict[str, Any]]) -> list[dict[str, Any]]:
    assertions: list[dict[str, Any]] = []
    for result in results:
        if str(result.get("command") or "").startswith("page-eval"):
            data = result.get("data")
            if isinstance(data, dict):
                payload = data.get("result")
                if isinstance(payload, dict):
                    assertions.append(payload)
    return assertions


def latest_page_eval_result(results: list[dict[str, Any]]) -> dict[str, Any] | None:
    for result in reversed(results):
        if str(result.get("command") or "").startswith("page-eval"):
            data = result.get("data")
            if isinstance(data, dict):
                payload = data.get("result")
                if isinstance(payload, dict):
                    return payload
    return None


def command_failures(results: list[dict[str, Any]]) -> list[str]:
    failures: list[str] = []
    for result in results:
        if result.get("ok"):
            continue
        command = str(result.get("command") or "<unknown>")
        data = result.get("data")
        message = ""
        if isinstance(data, dict):
            message = str(data.get("error") or data.get("message") or "")
        failures.append(f"{command}: {message or 'command failed'}")
    return failures


def evaluate(test: UiRegression, process: subprocess.CompletedProcess[str], results: list[dict[str, Any]]) -> tuple[bool, list[str], dict[str, Any] | None]:
    failures = command_failures(results)
    if process.returncode != 0 and not failures:
        failures.append(f"backdoor exited with code {process.returncode}")
    assertions = page_eval_results(results)
    assertion = assertions[-1] if assertions else None
    if not assertions:
        failures.append("missing page-eval assertion result")
    for item in assertions:
        if not bool(item.get("ok")):
            reason = item.get("reason")
            failures.append(str(reason or json.dumps(item, sort_keys=True)))
    return not failures, failures, assertion


def sanitize_test_id(test_id: str) -> str:
    return re.sub(r"[^A-Za-z0-9_.-]+", "-", test_id).strip("-") or "ui-regression"


def artifact_dir(test_id: str) -> Path:
    return ARTIFACT_ROOT / sanitize_test_id(test_id)


def timestamp() -> str:
    return time.strftime("%Y%m%d-%H%M%S")


def valid_png(path: Path) -> tuple[bool, str]:
    if not path.exists():
        return False, f"{path} missing"
    size = path.stat().st_size
    if size <= 0:
        return False, f"{path} is empty"
    with path.open("rb") as handle:
        signature = handle.read(8)
    if signature != b"\x89PNG\r\n\x1a\n":
        return False, f"{path} is not a PNG screenshot"
    try:
        with Image.open(path) as image:
            width, height = image.size
    except OSError as exc:
        return False, f"{path} could not be decoded: {exc}"
    if width < 96 or height < 80:
        return False, f"{path} is implausibly small for UI evidence ({width}x{height})"
    return True, ""


def supplemental_screenshot_paths(test_id: str, scratch_dir: Path) -> list[Path]:
    prefix = f"{sanitize_test_id(test_id)}-"
    return sorted(path for path in scratch_dir.glob(f"{prefix}*.png") if path.is_file())


def validate_screenshots(paths: list[Path]) -> list[str]:
    failures: list[str] = []
    for path in paths:
        ok, reason = valid_png(path)
        if not ok:
            failures.append(reason)
    return failures


def retain_screenshot(test_id: str, screenshot_path: Path, *, ok: bool, supplemental_paths: list[Path] | None = None) -> dict[str, Any]:
    root = artifact_dir(test_id)
    root.mkdir(parents=True, exist_ok=True)
    retained: dict[str, Any] = {
        "scratch": str(screenshot_path),
        "retained": None,
        "latestPass": None,
        "latestFailure": None,
        "supplemental": [],
    }
    supplemental_paths = supplemental_paths or []
    if not screenshot_path.exists():
        return retained

    if ok:
        pass_dir = root / "passes"
        pass_dir.mkdir(parents=True, exist_ok=True)
        target = pass_dir / f"{timestamp()}.png"
        shutil.copy2(screenshot_path, target)
        latest = root / "latest-pass.png"
        shutil.copy2(screenshot_path, latest)
        retained["retained"] = str(target)
        retained["latestPass"] = str(latest)
        passes = sorted(pass_dir.glob("*.png"), key=lambda p: p.stat().st_mtime, reverse=True)
        for old in passes[PASS_SCREENSHOT_LIMIT:]:
            old.unlink(missing_ok=True)
    else:
        target = root / "latest-failure.png"
        shutil.copy2(screenshot_path, target)
        retained["retained"] = str(target)
        retained["latestFailure"] = str(target)
    prefix = f"{sanitize_test_id(test_id)}-"
    for extra in supplemental_paths:
        if not extra.exists():
            continue
        label = extra.stem
        if label.startswith(prefix):
            label = label[len(prefix):]
        target = root / (f"latest-{label}.png" if ok else f"latest-failure-{label}.png")
        shutil.copy2(extra, target)
        retained["supplemental"].append(str(target))
    return retained


def elapsed_text(seconds: float) -> str:
    if seconds < 60.0:
        return f"{seconds:.0f}s"
    minutes = int(seconds // 60)
    remainder = int(seconds % 60)
    return f"{minutes}m{remainder:02d}s"


def run_backdoor_process(
    command: list[str],
    *,
    operation_timeout: float,
    telemetry_label: str | None = None,
    heartbeat_interval: float = 15.0,
) -> tuple[subprocess.CompletedProcess[str], int]:
    expected_results = command.count("--command")

    def commands_complete(stdout: str) -> bool:
        if not stdout.strip():
            return False
        try:
            return len(json_stream_loads(stdout, test_id=telemetry_label or "ui-regression")) >= expected_results
        except Exception:
            return False

    # Treat the regression's timeout as one overall operation budget rather than
    # multiplying it by every setup/assertion command. Playwright gets a generous
    # first-start allowance; the completion probe separately catches wrappers
    # that emit every result and then refuse to exit.
    outer_timeout = PLAYWRIGHT_TIMEOUT + 45.0 + max(30.0, operation_timeout)
    process, duration_ms, timed_out = run_with_watchdog(
        command,
        cwd=REPO_ROOT,
        timeout=outer_timeout,
        heartbeat_interval=heartbeat_interval,
        heartbeat=(lambda message: print(message, flush=True)) if telemetry_label else None,
        label=telemetry_label or "ui-regression",
        completion_probe=commands_complete,
        exit_grace=10.0,
    )
    if timed_out:
        process.stderr += (
            f"\nUI regression process watchdog fired after {duration_ms / 1000.0:.1f}s "
            f"(outer limit {outer_timeout:.0f}s).\n"
        )
    return process, duration_ms


def run_one(
    test: UiRegression,
    *,
    port: int,
    timeout: float,
    telemetry_label: str | None = None,
    heartbeat_interval: float = 15.0,
) -> dict[str, Any]:
    scratch_dir = BUILD_ROOT / "scratch"
    scratch_dir.mkdir(parents=True, exist_ok=True)
    screenshot_path = scratch_dir / f"{sanitize_test_id(test.id)}.png"
    screenshot_path.unlink(missing_ok=True)
    for old in supplemental_screenshot_paths(test.id, scratch_dir):
        old.unlink(missing_ok=True)

    command = backdoor_command(test, port=port, timeout=timeout, screenshot_path=screenshot_path)
    process, duration_ms = run_backdoor_process(
        command,
        operation_timeout=timeout,
        telemetry_label=telemetry_label,
        heartbeat_interval=heartbeat_interval,
    )

    parsed_results: list[dict[str, Any]] = []
    parse_error = None
    try:
        parsed_results = json_stream_loads(process.stdout, test_id=test.id)
    except Exception as exc:
        parse_error = str(exc)

    if parse_error:
        ok = False
        failures = [parse_error]
        assertion = None
    else:
        ok, failures, assertion = evaluate(test, process, parsed_results)

    supplemental_paths = supplemental_screenshot_paths(test.id, scratch_dir)
    screenshot_failures = validate_screenshots([screenshot_path, *supplemental_paths])
    if screenshot_failures:
        ok = False
        failures = [*failures, *screenshot_failures]

    screenshot_artifacts = retain_screenshot(test.id, screenshot_path, ok=ok, supplemental_paths=supplemental_paths)
    return {
        "id": test.id,
        "description": test.description,
        "ok": ok,
        "durationMs": duration_ms,
        "failures": failures,
        "assertion": assertion,
        "command": command,
        "processExitCode": process.returncode,
        "stdout": process.stdout,
        "stderr": process.stderr,
        "backdoorResults": parsed_results,
        "screenshots": screenshot_artifacts,
    }


def retryable_infra_failure(result: dict[str, Any]) -> bool:
    if result.get("ok"):
        return False
    assertion = result.get("assertion")
    backdoor_results = result.get("backdoorResults")
    failures = [str(item) for item in result.get("failures") or []]
    if not backdoor_results:
        return True
    if assertion is None and backdoor_results:
        first = backdoor_results[0]
        command = str(first.get("command") or "")
        if command.startswith(("new-box", "open", "status")) and not first.get("ok"):
            return True
    if any("backdoor returned no JSON" in failure for failure in failures):
        return True
    return False


def run_with_retries(
    test: UiRegression,
    *,
    port: int,
    timeout: float,
    retries: int,
    telemetry: bool = False,
    progress_label: str = "",
    heartbeat_interval: float = 15.0,
) -> dict[str, Any]:
    attempts: list[dict[str, Any]] = []
    for attempt in range(retries + 1):
        label = f"{progress_label}{test.id} attempt {attempt + 1}"
        if telemetry:
            print(f"RUN {label} port={port}", flush=True)
        result = run_one(
            test,
            port=port,
            timeout=timeout,
            telemetry_label=label if telemetry else None,
            heartbeat_interval=heartbeat_interval,
        )
        attempts.append(result)
        if result["ok"] or not retryable_infra_failure(result):
            break
        if telemetry and attempt < retries:
            print(f"RETRY {test.id}: infrastructure failure before assertion", flush=True)
    result = attempts[-1]
    result["attempt"] = len(attempts)
    if len(attempts) > 1:
        result["previousAttempts"] = [
            {
                "ok": item["ok"],
                "durationMs": item["durationMs"],
                "failures": item["failures"],
                "processExitCode": item["processExitCode"],
            }
            for item in attempts[:-1]
        ]
    return result


SIDECAR_URL_ENV = "AFIELD_CODE_USE_SEMANTIC_SIDECAR_URL"
SIDECAR_START_DEADLINE_SEC = 180.0


def sidecar_serves_this_workspace(url: str) -> bool:
    """Whether `url` is a healthy sidecar for *this* checkout.

    The workspace check is the point: a sidecar for a sibling worktree answers `/health` happily
    and then resolves the wrong symbols, which is a far worse failure than no sidecar at all.
    """
    try:
        with urllib.request.urlopen(f"{url}/health", timeout=5) as response:  # noqa: S310 - loopback only
            payload = json.loads(response.read().decode("utf-8"))
    except Exception:
        return False
    return bool(payload.get("ok")) and payload.get("workspaceRoot") == str(REPO_ROOT)


def ensure_completion_sidecar(selected: list[UiRegression], *, telemetry: bool) -> subprocess.Popen[Any] | None:
    """Start the AA completion sidecar the completion regressions need, if one is not already up.

    These tests assert against the Abstract Analysis backend, and they refuse — by design — to
    grade the K1 fallback, failing with "AA is not serving". The Field this harness drives does
    not inherit a sidecar URL, so before 2026-09-25 the prerequisite lived only in a comment above
    `COMPLETION_OWN_IMPORT_SNIPPET` telling a human to export one. Nothing did, and the whole
    suite is in no certification contract, so the three completion regressions had simply never
    been seen to pass. Starting it here is what makes the suite self-sufficient.

    Only started when a completion regression is actually selected, so `--id remote-ar-head` does
    not pay ~45s for a backend it will not use. An externally supplied URL always wins, and is
    never torn down by us.
    """
    if not any(test.id.startswith("completion-") for test in selected):
        return None

    existing = os.environ.get(SIDECAR_URL_ENV, "").strip()
    if existing:
        if not sidecar_serves_this_workspace(existing):
            print(f"WARNING {SIDECAR_URL_ENV}={existing} is not a healthy sidecar for {REPO_ROOT}; "
                  "completion regressions will fail rather than grade the K1 fallback.", flush=True)
        return None

    port = next((p for p in range(17971, 18040) if automation_port_is_available(p)), None)
    if port is None:
        print("WARNING no free port for the completion sidecar", flush=True)
        return None
    url = f"http://127.0.0.1:{port}"
    log_path = REPO_ROOT / "build" / "code-use-semantic-sidecar" / "ui-regressions-sidecar.log"
    log_path.parent.mkdir(parents=True, exist_ok=True)
    from verification_runtime import pinned_graalvm_args  # noqa: PLC0415
    wrapper = "gradlew.bat" if os.name == "nt" else "gradlew"
    command = [
        str(REPO_ROOT / wrapper), *pinned_graalvm_args(REPO_ROOT), "--no-daemon", "-p", "tools/code-use-semantic-sidecar", "run",
        f"--args=--port {port} --workspace {REPO_ROOT}",
    ]
    if telemetry:
        print(f"SIDECAR starting completion backend on {url} (log: {log_path})", flush=True)
    process = subprocess.Popen(  # noqa: S603
        command, cwd=str(REPO_ROOT), stdout=log_path.open("w", encoding="utf-8"),
        stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, text=True, start_new_session=True,
    )
    deadline = time.monotonic() + SIDECAR_START_DEADLINE_SEC
    while time.monotonic() < deadline:
        if process.poll() is not None:
            print(f"WARNING completion sidecar exited with {process.returncode} before becoming "
                  f"healthy; see {log_path}", flush=True)
            return None
        if sidecar_serves_this_workspace(url):
            os.environ[SIDECAR_URL_ENV] = url
            if telemetry:
                print(f"SIDECAR ready on {url}", flush=True)
            return process
        time.sleep(1.0)
    print(f"WARNING completion sidecar did not become healthy in {SIDECAR_START_DEADLINE_SEC:.0f}s; "
          f"see {log_path}", flush=True)
    stop_completion_sidecar(process)
    return None


def stop_completion_sidecar(process: subprocess.Popen[Any] | None) -> None:
    """Tear down a sidecar we started. Backlog #84 is the cost of not doing this."""
    if process is None or process.poll() is not None:
        return
    try:
        os.killpg(os.getpgid(process.pid), signal.SIGTERM)
    except (ProcessLookupError, PermissionError, OSError):
        process.terminate()
    try:
        process.wait(timeout=20)
    except subprocess.TimeoutExpired:
        try:
            os.killpg(os.getpgid(process.pid), signal.SIGKILL)
        except (ProcessLookupError, PermissionError, OSError):
            process.kill()


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--id", action="append", dest="ids", help="Run only the named regression id.")
    parser.add_argument("--port", type=int, default=9490)
    parser.add_argument("--timeout", type=float, default=DEFAULT_TIMEOUT)
    parser.add_argument("--results", default=str(RESULTS_PATH))
    parser.add_argument("--fail-fast", action="store_true")
    parser.add_argument("--retries", type=int, default=1, help="Retry pre-assertion infrastructure failures.")
    parser.add_argument("--heartbeat-interval", type=float, default=15.0, help="Seconds between progress heartbeats while a regression is running.")
    parser.add_argument("--json", action="store_true")
    return parser.parse_args()


def run(args: argparse.Namespace) -> int:
    files = prepare_generated_files()
    selected = tests(files, port=args.port, timeout=args.timeout)
    if args.ids:
        wanted = set(args.ids)
        selected = [test for test in selected if test.id in wanted]
    if not selected:
        raise SystemExit("No UI regressions matched the requested filters.")

    results: list[dict[str, Any]] = []
    passed = 0
    failed = 0
    sidecar = ensure_completion_sidecar(selected, telemetry=not args.json)
    try:
        for index, test in enumerate(selected):
            result = run_with_retries(
                test,
                port=args.port + index,
                timeout=args.timeout,
                retries=max(0, args.retries),
                telemetry=not args.json,
                progress_label=f"[{index + 1}/{len(selected)}] ",
                heartbeat_interval=args.heartbeat_interval,
            )
            results.append(result)
            if result["ok"]:
                passed += 1
            else:
                failed += 1
            if not args.json:
                status = "PASS" if result["ok"] else "FAIL"
                attempt_text = f" attempt {result['attempt']}" if result.get("attempt", 1) > 1 else ""
                print(f"{status} {test.id} ({result['durationMs']} ms){attempt_text}")
                for failure in result["failures"]:
                    print(f"  {failure}")
                retained = result.get("screenshots", {}).get("retained")
                if retained:
                    print(f"  screenshot: {retained}")
            if failed and args.fail_fast:
                break
    finally:
        stop_completion_sidecar(sidecar)

    report = {
        "selectedCount": len(selected),
        "passed": passed,
        "failed": failed,
        "passScreenshotLimit": PASS_SCREENSHOT_LIMIT,
        "artifactRoot": str(ARTIFACT_ROOT),
        "results": results,
    }
    results_path = Path(args.results)
    if not results_path.is_absolute():
        results_path = REPO_ROOT / results_path
    results_path.parent.mkdir(parents=True, exist_ok=True)
    results_path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")

    if args.json:
        print(json.dumps(report, indent=2))
    else:
        print(f"Summary: {passed} passed, {failed} failed")
        print(f"Results: {results_path}")
        print(f"Artifacts: {ARTIFACT_ROOT}")
    return 0 if failed == 0 else 1


def main() -> int:
    args = parse_args()
    stream = sys.stderr if args.json else sys.stdout
    with verification_lock(
        REPO_ROOT,
        label="browser UI regression suite",
        progress=lambda message: print(message, file=stream, flush=True),
        heartbeat_interval=args.heartbeat_interval,
    ):
        return run(args)


if __name__ == "__main__":
    raise SystemExit(main())

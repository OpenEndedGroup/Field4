/**
 * Screenshot and video capture of Field's browser UI, used by the backdoor and the docs runner.
 *
 * Captures go through the server's shared Playwright page. [captureBoxScreenshot] and
 * [captureWindowScreenshot] answer the agent capture requests for one box's output or the whole
 * window, [openEditorForCapture] opens a box's editor first so inline visualizers are on screen, and
 * [captureBoxVideo] and [captureWindowVideo] record frames over CDP and encode them to MP4 with
 * ffmpeg. Before each capture a preparation script waits for the page to settle, with every wait
 * bounded so that a page that never paints fails with a message naming what was pending.
 * [trimUniformEdgePixels] crops uniform borders from the result.
 *
 * [DocsUiDriver] is the object a docs `drive` script uses to act on the page during a recording,
 * and [DocsUiRecorder] runs the recording beside it. [Box.screenshot] is the box-code entry point.
 */

package afield.tools.docs

import afield.ai.conversation.images
import afield.app.diagnostics.Named
import afield.app.diagnostics.named
import afield.app.protocol.handlers
import afield.app.protocol.payload
import afield.data.table.div
import afield.data.table.minus
import afield.data.table.plus
import afield.data.table.rem
import afield.data.table.times
import afield.document.graph.box
import afield.document.graph.intro
import afield.document.graph.layers
import afield.document.graph.nested
import afield.runtime.execution.plus
import afield.runtime.lifecycle.Framer
import afield.runtime.lifecycle.Frames
import afield.runtime.lifecycle.early
import afield.runtime.lifecycle.end
import afield.runtime.lifecycle.forever
import afield.runtime.lifecycle.loop
import afield.runtime.lifecycle.plus
import afield.runtime.lifecycle.rem
import afield.runtime.lifecycle.then
import afield.ui.notation.center
import afield.ui.notation.long
import afield.ui.notation.string
import afield.ui.notation.with
import afield.ui.output.history
import afield.ui.output.md
import afield.ui.output.templates.filter
import afield.ui.visualization.facts
import afield.ui.visualization.menu

import afield.app.protocol.AgentBoxScreenshot
import afield.app.protocol.AgentBoxVideo
import afield.app.protocol.AgentOpenEditorRequest
import afield.app.protocol.AgentOpenEditorResponse
import afield.app.protocol.AgentPlaywrightInputRequest
import afield.app.protocol.AgentPlaywrightInputResponse
import afield.app.protocol.AgentScreenshotResponse
import afield.app.protocol.AgentVideoResponse
import afield.app.protocol.AgentWindowScreenshot
import afield.app.protocol.AgentWindowVideo
import afield.app.protocol.BoxScreenshotRequest
import afield.app.protocol.BoxScreenshotResponse
import afield.app.protocol.Execute
import afield.app.protocol.Rect
import afield.app.protocol.WindowScreenshotRequest
import afield.app.protocol.WindowScreenshotResponse
import afield.app.protocol.handle
import afield.app.protocol.send
import afield.app.server.SessionInformation
import afield.app.server.globalPlaywriteContext
import afield.app.server.outputsDelivered
import afield.app.server.playwrightDispatcher
import afield.app.server.playwrightScope
import afield.audio.synth.*
import afield.data.table.cell
import afield.data.table.get
import afield.document.graph.Box
import afield.document.graph.RunningState
import afield.document.graph.captureLaunchEpoch
import afield.graphics.vulkan.*
import afield.media.stream.*
import afield.media.video.*
import afield.runtime.lifecycle.AnimationClock
import afield.runtime.lifecycle.Runloop
import afield.runtime.lifecycle.frames
import afield.runtime.lifecycle.map
import afield.ui.visualization.h

import afield.app.diagnostics.logging.lprintln
import afield.graphics.shader._fieldProbe
import com.microsoft.playwright.Page
import com.microsoft.playwright.options.Clip
import com.microsoft.playwright.options.ScreenshotType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonElement
import java.awt.image.Raster
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Consumer
import java.util.Locale
import java.util.UUID
import javax.imageio.ImageIO

private const val SCREENSHOT_PREP_TIMEOUT_MS = 12_000
private const val SCREENSHOT_POLL_INTERVAL_MS = 60

/**
 * How long past `prepTimeoutMs` one await in a preparation script may hold it.
 *
 * The prep loops stop *retrying* at `prepTimeoutMs`, but a single await can outlive that: the
 * prepare hook can return a promise that never settles, and an animation frame never arrives on a
 * page that is not rendering (headless, GPU-starved, or busy with a heavy WebGL scene). Every such
 * await, and the script as a whole, is raced against `prepTimeoutMs` plus this margin, so the answer
 * is a failure naming what was pending rather than a promise that never settles.
 */
internal const val SCREENSHOT_PREP_HARD_MARGIN_MS = 2_000

/**
 * How long past the script's own hard deadline the Playwright driver waits before giving up on it,
 * for a page that cannot run the script's timers at all. See [evaluateWithin].
 */
internal const val SCREENSHOT_PREP_DRIVER_MARGIN_MS = 3_000

/**
 * Opens the message of a preparation that ran out its hard deadline. That is a fault of the page,
 * not of the box's content, so a caller holding the page ([afield.ai.agent.BoxOutputCapture]) replaces
 * it instead of asking the same page again.
 */
internal const val SCREENSHOT_PREP_STALLED = "screenshot prep stalled"

/**
 * How long to wait for a box's output layout to STOP MOVING before measuring and shooting.
 *
 * `wait=` in a fence is an author's guess at how long content takes to appear, and a guess that is
 * too short produces two failures at once: the picture is of a half-built widget, and the clip is
 * measured from a container that had not finished growing. Both shipped -- a waveform published as a
 * blur, and a signal-panel capture with a thousand pixels of empty black below its content.
 */
private const val SCREENSHOT_STABLE_TIMEOUT_MS = 8_000

/** Consecutive equal geometry samples that count as "layout has settled". */
private const val SCREENSHOT_STABLE_SAMPLES = 3
private const val PLAYWRIGHT_SCREENSHOT_TIMEOUT_MS = 15_000.0
private const val PLAYWRIGHT_VIDEO_FRAME_TIMEOUT_MS = 120_000.0

/** Fraction of a recording's consecutive frame pairs that must differ materially. */
private const val MIN_VIDEO_MOVED_FRACTION = 0.20

/**
 * Thumbnail width used to compare frames, chosen by measurement rather than taste.
 *
 * Too coarse and the change vanishes: an inline visualizer decoration occupies a tiny part of a
 * 1680x2440 editor capture, and at 32 wide a replica of this metric scored the *fixed* recordings
 * 0 of 35 -- it would have failed every video. At 128 the same replica separates cleanly, scoring
 * the broken recordings 3 of 35 and the fixed ones 15-17 of 35 against a floor of 7.
 */
private const val SIGNATURE_WIDTH = 128

/** Per-cell grey difference that counts as a change, out of 255. */
private const val SIGNATURE_CELL_TOLERANCE = 8

/**
 * Thumbnail cells that must change for a frame pair to count as moved.
 *
 * An absolute count, not a fraction of the frame, and that distinction is the whole point. As a
 * fraction (0.5% of the thumbnail) this asked "how much of the picture changed", which scales with
 * how much *empty space* surrounds the animation: `running_and_stopping.mp4` is a 15px disc and a
 * one-tick-per-four-frames row inside a 1130x622 capture, and its moving pairs change 10-28 of 8960
 * cells -- 0.1-0.3%, against a threshold of 45 cells. It scored 4 of 159 and was refused, while
 * being frame-for-frame exactly the movie the page describes.
 *
 * Four cells is measured against both ends. Signal: the 93 moving pairs of that recording sit at a
 * median of 11 cells. Noise: its 66 deliberately frozen tail pairs -- same encoder, same tolerance,
 * a genuinely static picture -- scored 0 cells, every one of them. That is the floor this has to
 * clear, and it is zero, because [SIGNATURE_CELL_TOLERANCE] on a box-averaged thumbnail has already
 * discarded the encoder noise that made a byte comparison lie. The recordings this guard was built
 * to catch repeat the *same picture*, so they score at that same zero and are still caught.
 */
private const val SIGNATURE_MOVED_CELLS = 4

data class UniformEdgeTrimResult(
    val trimmed: Boolean,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0
)

private fun isUniformSamples(samples: IntArray, bands: Int): Boolean {
    if (samples.size <= bands) {
        return true
    }
    for (index in bands until samples.size step bands) {
        for (band in 0 until bands) {
            if (samples[index + band] != samples[band]) {
                return false
            }
        }
    }
    return true
}

private fun isUniformRow(raster: Raster, y: Int, left: Int, right: Int): Boolean {
    if (right <= left) {
        return true
    }
    val samples = raster.getPixels(left, y, right - left + 1, 1, null as IntArray?)
    return isUniformSamples(samples, raster.numBands)
}

private fun isUniformColumn(raster: Raster, x: Int, top: Int, bottom: Int): Boolean {
    if (bottom <= top) {
        return true
    }
    val samples = raster.getPixels(x, top, 1, bottom - top + 1, null as IntArray?)
    return isUniformSamples(samples, raster.numBands)
}

fun trimUniformEdgePixels(path: Path): UniformEdgeTrimResult {
    val filename = path.fileName?.toString()?.lowercase() ?: return UniformEdgeTrimResult(trimmed = false)
    if (!filename.endsWith(".png")) {
        return UniformEdgeTrimResult(trimmed = false)
    }

    val image = ImageIO.read(path.toFile()) ?: return UniformEdgeTrimResult(trimmed = false)
    if (image.width <= 1 || image.height <= 1) {
        return UniformEdgeTrimResult(trimmed = false)
    }
    val raster = image.raster

    var left = 0
    var right = image.width - 1
    var top = 0
    var bottom = image.height - 1

    while (top <= bottom && isUniformRow(raster, top, left, right)) {
        top += 1
    }
    while (bottom >= top && isUniformRow(raster, bottom, left, right)) {
        bottom -= 1
    }
    while (left <= right && top <= bottom && isUniformColumn(raster, left, top, bottom)) {
        left += 1
    }
    while (right >= left && top <= bottom && isUniformColumn(raster, right, top, bottom)) {
        right -= 1
    }

    if (left == 0 && top == 0 && right == image.width - 1 && bottom == image.height - 1) {
        return UniformEdgeTrimResult(trimmed = false)
    }
    if (left > right || top > bottom) {
        return UniformEdgeTrimResult(trimmed = false)
    }

    val trimmedWidth = right - left + 1
    val trimmedHeight = bottom - top + 1
    val trimmedImage = image.getSubimage(left, top, trimmedWidth, trimmedHeight)
    if (!ImageIO.write(trimmedImage, "png", path.toFile())) {
        return UniformEdgeTrimResult(trimmed = false)
    }

    return UniformEdgeTrimResult(
        trimmed = true,
        left = left,
        top = top,
        right = image.width - 1 - right,
        bottom = image.height - 1 - bottom
    )
}

private fun postProcessScreenshot(path: Path) {
    runCatching {
        trimUniformEdgePixels(path)
    }.onSuccess { result ->
        if (result.trimmed) {
            lprintln(
                "info,screenshot",
                "Trimmed uniform border from $path (left=${result.left}, top=${result.top}, right=${result.right}, bottom=${result.bottom})"
            )
        }
    }.onFailure {
        lprintln("warning,screenshot", "Uniform-edge trim failed for $path: ${it.message}")
    }
}

  private fun responseString(value: Any?): String = when (value) {
    null -> ""
    is String -> value
    else -> value.toString()
  }

  private fun responseDouble(map: Map<*, *>, key: String): Double? =
    (map[key] as? Number)?.toDouble()

  private fun locateBoxPoint(page: Page, uid: String): Pair<Double, Double> {
    val raw = page.evaluate(
      """
      async (uid) => {
        const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
        const findBox = (targetUid) => {
        const boxes = Array.from((document.body && document.body.getElementsByClassName("box")) || []);
        return boxes.find((element) => {
          const candidate = element.uid || element.getAttribute("uid") || element.getAttribute("data-uid");
          return candidate === targetUid;
        }) || null;
        };
        const deadline = Date.now() + ${SCREENSHOT_PREP_TIMEOUT_MS};
        while (Date.now() < deadline) {
        const box = findBox(uid);
        if (box) {
          const rect = box.getBoundingClientRect();
          if (rect.width > 0 && rect.height > 0) {
          return {
            x: rect.left + rect.width / 2,
            y: rect.top + rect.height / 2,
          };
          }
        }
        await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
        }
        return null;
      }
      """.trimIndent(),
      uid
    )
    val point = raw as? Map<*, *> ?: error("Box $uid was not found in the current page")
    val x = responseDouble(point, "x") ?: error("Box $uid did not provide an x coordinate")
    val y = responseDouble(point, "y") ?: error("Box $uid did not provide a y coordinate")
    return x to y
  }

  private fun moveMouseInSteps(page: Page, startX: Double, startY: Double, endX: Double, endY: Double, steps: Int) {
    val safeSteps = maxOf(1, steps)
    for (step in 1..safeSteps) {
      val t = step.toDouble() / safeSteps.toDouble()
      val x = startX + (endX - startX) * t
      val y = startY + (endY - startY) * t
      page.mouse().move(x, y)
      page.waitForTimeout(16.0)
    }
  }

  private fun focusFieldPage(page: Page) {
    page.evaluate(
      """
      () => {
        if (window.focus) {
          window.focus();
        }
        const active = document.activeElement;
        const hasSpecificFocus = active &&
          active !== document.body &&
          active !== document.documentElement;
        if (!hasSpecificFocus && document.body && document.body.focus) {
          document.body.focus();
        }
        return true;
      }
      """.trimIndent()
    )
  }

  private fun evaluatePageScript(page: Page, request: AgentPlaywrightInputRequest): Pair<JsonElement, String> {
    val source = request.script ?: error("pageEval requires script")
    val mode = request.scriptMode.ifBlank { "expression" }
    if (mode !in setOf("expression", "body")) {
      error("pageEval scriptMode must be 'expression' or 'body'")
    }

    val view = request.viewUid?.let { locateBoxView(page, it, request.viewChannel) }
    // A three.js view runs the script in its own page; any other output gets it as `view`.
    val frame = view?.asElement()?.let { element ->
      if (element.evaluate("(e) => e.tagName === 'IFRAME'") == true) element.contentFrame() else null
    }
    val raw = try {
      if (frame != null) frame.evaluate(PAGE_EVAL_WRAPPER, mapOf("source" to source, "mode" to mode, "view" to null))
      else page.evaluate(PAGE_EVAL_WRAPPER, mapOf("source" to source, "mode" to mode, "view" to view))
    } finally {
      view?.dispose()
    }
    val result = raw as? Map<*, *> ?: error("pageEval returned an invalid response")
    if (result["ok"] != true) {
      error(responseString(result["message"]).ifBlank { "pageEval failed" })
    }
    val json = responseString(result["json"]).ifBlank { "null" }
    val message = responseString(result["message"])
    return Json.parseToJsonElement(json) to message
  }

  /**
   * The element of box [uid]'s output [channel] (the first holding a three.js view when null): the view's iframe,
   * or the output's content. Fails naming the box's channels when there is no such output.
   */
  private fun locateBoxView(page: Page, uid: String, channel: String?): com.microsoft.playwright.JSHandle {
    val handle = page.evaluateHandle(
      """
      ({ uid, channel }) => {
        const box = [...document.querySelectorAll('.box')].find((b) => b.uid === uid);
        if (!box) return 'no box ' + uid + ' on the page';
        const all = [...box.querySelectorAll('.outputArea .disclosure')].filter((d) => d.closest('.box') === box);
        const three = (d) => d.querySelector('iframe[src*="/threejs"]');
        const d = channel ? all.find((x) => x.__disclosureId === channel) : (all.find(three) || all[0]);
        if (!d) return 'box ' + (box.name || uid) + ' has no output' + (channel ? ' "' + channel + '"' : '') +
          (all.length ? ' (its outputs: ' + all.map((x) => x.__disclosureId).join(', ') + ')' : '');
        return three(d) || d.querySelector('.disclosure-content') || d;
      }
      """.trimIndent(),
      mapOf("uid" to uid, "channel" to channel)
    )
    if (handle.asElement() == null) {
      val why = runCatching { handle.jsonValue() as? String }.getOrNull()
      handle.dispose()
      error(why ?: "no output of box $uid")
    }
    return handle
  }

  private fun performWindowAction(page: Page, request: AgentPlaywrightInputRequest): Pair<JsonElement?, String> {
    when (request.action) {
      "keyPress" -> {
        val key = request.key ?: error("keyPress requires a key")
        val selector = request.selector
        if (!selector.isNullOrBlank()) page.locator(selector).press(key) else page.keyboard().press(key)
      }
      "keyDown" -> {
        val key = request.key ?: error("keyDown requires a key")
        val selector = request.selector
        if (!selector.isNullOrBlank()) {
          page.locator(selector).focus()
        }
        page.keyboard().down(key)
      }
      "keyUp" -> {
        val key = request.key ?: error("keyUp requires a key")
        val selector = request.selector
        if (!selector.isNullOrBlank()) {
          page.locator(selector).focus()
        }
        page.keyboard().up(key)
      }
      "typeText" -> {
        // Type a run of characters through the real keyboard so that per-key
        // handlers (autocomplete, etc.) fire exactly as they do for a human.
        val text = request.script ?: request.key ?: error("typeText requires text (script or key)")
        val selector = request.selector
        if (!selector.isNullOrBlank()) page.locator(selector).focus()
        page.keyboard().type(text)
      }
      "clickBox" -> {
        val uid = request.uid ?: error("clickBox requires a uid")
        val (x, y) = locateBoxPoint(page, uid)
        page.mouse().move(x, y)
        page.mouse().click(x, y)
      }
      "clickSelector" -> {
        val selector = request.selector ?: error("clickSelector requires a selector")
        // The first VISIBLE match: a page that has opened inline or embedded editors holds hidden
        // `.monaco-editor`s too, and a click on the first one in the DOM waits out its timeout.
        page.locator("$selector >> visible=true").first().click()
      }
      "hover" -> {
        val selector = request.selector
        val uid = request.uid
        when {
          !selector.isNullOrBlank() -> page.locator("$selector >> visible=true").first().hover()
          !uid.isNullOrBlank() -> {
            val (x, y) = locateBoxPoint(page, uid)
            page.mouse().move(x, y)
          }
          else -> error("hover requires a selector or uid")
        }
      }
      "dragBox" -> {
        val uid = request.uid ?: error("dragBox requires a uid")
        val (startX, startY) = locateBoxPoint(page, uid)
        val endX = startX + request.dx
        val endY = startY + request.dy
        page.mouse().move(startX, startY)
        page.mouse().down()
        moveMouseInSteps(page, startX, startY, endX, endY, request.steps)
        if (!request.hold) {
          page.mouse().up()
        }
      }
      "mouseUp" -> page.mouse().up()
      // The capture page's size in CSS px (dx by dy); zero puts back the shared page's own size. For a
      // test that must see Field in a window shaped like a person's, such as one saving canvas
      // bookmarks for a 16:9 flight.
      "setViewport" -> {
        if (request.dx <= 0.0 || request.dy <= 0.0) {
          page.setViewportSize(afield.app.server.PLAYWRIGHT_VIEWPORT_WIDTH, afield.app.server.PLAYWRIGHT_VIEWPORT_HEIGHT)
        } else {
          require(request.dx in 200.0..8000.0 && request.dy in 200.0..8000.0) { "setViewport takes 200 to 8000 CSS px a side" }
          page.setViewportSize(request.dx.toInt(), request.dy.toInt())
        }
        page.evaluate("() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r)))")
      }
      "showHistory" -> {
        val raw = page.evaluate(
          """
          (filename) => {
            const target = filename || window.currentDocumentFilename || "default";
            if (typeof window.switchToHistoryForFile !== "function") {
            return { ok: false, message: "switchToHistoryForFile is unavailable" };
            }
            window.switchToHistoryForFile(target);
            return { ok: true, message: target };
          }
          """.trimIndent(),
          request.filename
        )
        val result = raw as? Map<*, *> ?: error("showHistory returned an invalid response")
        if (result["ok"] != true) {
          error(responseString(result["message"]).ifBlank { "showHistory failed" })
        }
      }
      "pageEval" -> {
        val result = evaluatePageScript(page, request)
        if (request.waitMs > 0.0) {
          page.waitForTimeout(request.waitMs)
        }
        return result
      }
      else -> error("Unsupported Playwright action '${request.action}'")
    }

    if (request.waitMs > 0.0) {
      page.waitForTimeout(request.waitMs)
    }
    return null to ""
  }

  fun performPlaywrightInput(info: SessionInformation, request: AgentPlaywrightInputRequest): AgentPlaywrightInputResponse {
    val page = globalPlaywriteContext ?: return AgentPlaywrightInputResponse(
      ok = false,
      action = request.action,
      key = request.key,
      uid = request.uid,
      documentName = info.documentName,
      scratch = info.ephemeral,
      sessionKey = info.filename,
      message = "Playwright is not active"
    )

    return runCatching {
      val (result, actionMessage) = performWindowAction(page, request)
      AgentPlaywrightInputResponse(
        ok = true,
        action = request.action,
        key = request.key,
        uid = request.uid,
        documentName = info.documentName,
        scratch = info.ephemeral,
        sessionKey = info.filename,
        result = result,
        message = actionMessage
      )
    }.getOrElse {
      AgentPlaywrightInputResponse(
        ok = false,
        action = request.action,
        key = request.key,
        uid = request.uid,
        documentName = info.documentName,
        scratch = info.ephemeral,
        sessionKey = info.filename,
        message = it.message ?: "Playwright input failed"
      )
    }
  }

private fun BoxScreenshotRequest.toPlaywrightArg(): Map<String, Any?> = mapOf(
    "uid" to uid,
    "padding" to padding,
    "panIntoView" to panIntoView,
    "hideMonaco" to hideMonaco,
    "openOutputs" to openOutputs,
    "expectOutputs" to expectOutputs,
    "preserveSelection" to preserveSelection,
    "includeNotifications" to includeNotifications,
    "openDetails" to openDetails,
    "isolate" to isolate,
    "excludeChannels" to excludeChannels
)

private fun WindowScreenshotRequest.toPlaywrightArg(): Map<String, Any?> = mapOf(
    "uid" to uid,
    "property" to property,
    "panIntoView" to panIntoView,
    "showEditor" to showEditor,
    "openOutputs" to openOutputs,
    "expectOutputs" to expectOutputs,
    "editorOnly" to editorOnly,
    "padding" to padding,
    "waitMs" to waitMs,
    "preserveSelection" to preserveSelection,
    "includeNotifications" to includeNotifications
)

/**
 * The page side of `pageEval`: runs `source` as an expression or a function body (with `view` bound when given)
 * and answers its value as JSON text, elements and functions described rather than dropped.
 */
private val PAGE_EVAL_WRAPPER = """
      async ({ source, mode, view }) => {
        const AsyncFunction = Object.getPrototypeOf(async function () {}).constructor;
        const replacer = (_key, value) => {
          if (typeof value === "bigint") return value.toString();
          if (typeof value === "function") return `[Function ${'$'}{value.name || "anonymous"}]`;
          if (value instanceof Element) {
            return {
              tagName: value.tagName,
              id: value.id || "",
              className: typeof value.className === "string" ? value.className : "",
              textContent: value.textContent || ""
            };
          }
          return value;
        };

        // With a view (a box's output, `page-eval --view`), the script sees it as `view`.
        const value = view
          ? (mode === "body"
            ? await new AsyncFunction("view", source).call(window, view)
            : await new AsyncFunction("view", "__source", "return await eval(__source)").call(window, view, source))
          : mode === "body"
            ? await new AsyncFunction(source).call(window)
            : await (0, eval)(source);

        if (value === undefined) {
          return { ok: true, json: "null", message: "Evaluation returned undefined" };
        }

        const json = JSON.stringify(value, replacer);
        if (json === undefined) {
          return { ok: true, json: "null", message: `Evaluation returned ${'$'}{typeof value}` };
        }
        return { ok: true, json, message: "" };
      }
""".trimIndent()

/**
 * [Page.evaluate] of an async [script], with a wall clock the page cannot hold open.
 *
 * `Page.evaluate` has no timeout, and every capture is marshalled onto the one "afield-playwright"
 * thread. On 2026-10-06 (house host, port 9835) a single box-prep evaluate on an AI4 capture page
 * held that thread for about 50 minutes, and every capture tool in every document waited behind it
 * until chrome-headless-shell was killed. Issued as `waitForFunction`, the call carries a timeout the
 * driver enforces whatever the page is doing: the wrapper returns a promise, which is truthy, so the
 * function runs once and the call answers with what that promise resolves to. (Where `evaluate`
 * fails when a navigation destroys the page's context, this runs the function again in the new one.)
 */
internal fun evaluateWithin(page: Page, script: String, arg: Any?, timeoutMs: Int, what: String): Any? {
    val handle = try {
        page.waitForFunction(
            "(arg) => Promise.resolve(($script)(arg))", arg,
            Page.WaitForFunctionOptions().setTimeout(timeoutMs.toDouble())
        )
    } catch (e: com.microsoft.playwright.TimeoutError) {
        throw IllegalStateException(
            "$what did not answer within $timeoutMs ms; the page is not responding", e
        )
    }
    return try {
        handle.jsonValue()
    } finally {
        runCatching { handle.dispose() }
    }
}

/**
 * The deadlines shared by the box and window preparation scripts: `deadline` ends retrying, and
 * `hardDeadline` ([SCREENSHOT_PREP_HARD_MARGIN_MS] later) ends any single await. `bounded` races one
 * await on the page's own machinery against it, `finishBy` races the whole script, and both answer a
 * [SCREENSHOT_PREP_STALLED] failure that names what was pending.
 */
private fun prepDeadlinesJs(prepTimeoutMs: Int, kind: String, noUid: String): String = """
          const startedAt = Date.now();
          const deadline = startedAt + $prepTimeoutMs;
          const hardDeadline = deadline + $SCREENSHOT_PREP_HARD_MARGIN_MS;
          const untilHardDeadline = () => Math.max(0, hardDeadline - Date.now());
          let lastMessage = "Timed out waiting for $kind screenshot prep";
          let pending = null;
          const expired = {};
          const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
          const bounded = (what, value) => new Promise((resolve, reject) => {
            pending = what;
            const timer = setTimeout(() => reject(expired), untilHardDeadline());
            Promise.resolve(value).then(
              (result) => { clearTimeout(timer); pending = null; resolve(result); },
              (error) => { clearTimeout(timer); pending = null; reject(error); }
            );
          });
          const nextFrame = () => bounded(
            "an animation frame (the page is not rendering)",
            new Promise((resolve) => requestAnimationFrame(() => resolve(null)))
          );
          const settle = async (frames) => {
            for (let index = 0; index < frames; index += 1) {
              await nextFrame();
            }
          };
          const stalled = (request) => JSON.stringify({
            uid: request && request.uid ? request.uid : $noUid,
            success: false,
            message: `$SCREENSHOT_PREP_STALLED: $kind prep gave up after ${'$'}{Date.now() - startedAt} ms` +
              (pending ? ` waiting for ${'$'}{pending}` : "") + `; last check: ${'$'}{lastMessage}`
          });
          const finishBy = (request, work) => new Promise((resolve, reject) => {
            const timer = setTimeout(() => resolve(stalled(request)), untilHardDeadline());
            work().then(
              (result) => { clearTimeout(timer); resolve(result); },
              (error) => { clearTimeout(timer); error === expired ? resolve(stalled(request)) : reject(error); }
            );
          });
"""

private fun prepWallClockMs(prepTimeoutMs: Int) =
    prepTimeoutMs + SCREENSHOT_PREP_HARD_MARGIN_MS + SCREENSHOT_PREP_DRIVER_MARGIN_MS

internal fun requestBoxScreenshot(page: Page, req: BoxScreenshotRequest, prepTimeoutMs: Int = SCREENSHOT_PREP_TIMEOUT_MS): BoxScreenshotResponse {
    val raw = evaluateWithin(
        page,
        """
        async (request) => {
${prepDeadlinesJs(prepTimeoutMs, "box", "\"\"")}
          const findBox = (uid) => {
            const boxes = Array.from((document.body && document.body.getElementsByClassName("box")) || []);
            return boxes.find((element) => {
              const candidate = element.uid || element.getAttribute("uid") || element.getAttribute("data-uid");
              return candidate === uid;
            }) || null;
          };
          const pageReady = () => {
            const currentUrl = String(window.location && window.location.href ? window.location.href : "");
            return !!document.body &&
              !!document.getElementById("overlaycanvas") &&
              !currentUrl.startsWith("about:") &&
              window.fieldClientOpen === true &&
              window.fieldBackdoorDisconnectedOverlayActive !== true &&
              window.fieldBackdoorUiReady === true &&
              typeof window.fieldBackdoorPrepareBoxScreenshot === "function";
          };
          const pageDebug = () => {
            const boxes = Array.from((document.body && document.body.getElementsByClassName("box")) || []);
            return JSON.stringify({
              href: String(window.location && window.location.href ? window.location.href : ""),
              readyState: String(document.readyState || ""),
              fieldClientOpen: window.fieldClientOpen === true,
              disconnectedOverlayActive: window.fieldBackdoorDisconnectedOverlayActive === true,
              uiReady: window.fieldBackdoorUiReady === true,
              currentDocumentFilename: window.currentDocumentFilename || null,
              currentDocumentSessionKey: window.currentDocumentSessionKey || null,
              currentDocumentScratch: window.currentDocumentScratch === true,
              boxCount: boxes.length,
              boxes: boxes.slice(0, 8).map((element) => ({
                uid: element.uid || element.getAttribute("uid") || element.getAttribute("data-uid") || "",
                className: String(element.className || ""),
                text: String(element.textContent || "").trim().slice(0, 80)
              }))
            });
          };
          const decode = (value) => {
            if (typeof value !== "string") {
              return null;
            }
            try {
              return JSON.parse(value);
            } catch (error) {
              return null;
            }
          };
          const blockedStatusText = (value) => {
            const text = String(value || "").trim().toLowerCase();
            if (!text) {
              return false;
            }
            return text.includes("connecting") ||
              text.includes("loading") ||
              text.includes("disconnected") ||
              text.includes("waiting for audio") ||
              text.includes("waiting for state");
          };
          const materialiseDeferredFrame = (iframe) => {
            // A `loading="lazy"` frame outside the viewport never fetches, and its untouched
            // about:blank document reports readyState "complete" -- so it reads as READY while
            // being empty, and the status checks never see the frame's own "connecting..."
            // because about:blank has no #status element. Promote it and let the browser start.
            // Everything after this is the existing readiness logic, which is right once reached.
            if (iframe.getAttribute("loading") === "lazy") {
              iframe.setAttribute("loading", "eager");
              try {
                iframe.scrollIntoView({ block: "center", inline: "nearest" });
              } catch (error) {
                /* scrollIntoView options are advisory */
              }
              const src = iframe.getAttribute("src");
              if (src) {
                iframe.setAttribute("src", src);
              }
            }
          };
          const iframeNavigated = (iframe) => {
            const src = iframe.getAttribute("src");
            if (!src || src === "about:blank") {
              return true;
            }
            try {
              const doc = iframe.contentDocument;
              if (!doc) {
                return true;
              }
              const url = String(doc.URL || "");
              return url !== "" && url !== "about:blank";
            } catch (error) {
              return true;
            }
          };
          const iframeBlocker = (iframe) => {
            try {
              const doc = iframe.contentDocument;
              // Chromium gives a cross-origin frame's contentDocument as null rather than throwing
              // the SecurityError handled below; a same-origin frame always has a document.
              if (!doc) return null;
              if (doc.readyState !== "complete") return "iframe document is still loading";
              // A loaded document can still be waiting for geometry, tool imports or async mount.
              const viewer = iframe.contentWindow.FieldViewer?.captureStatus?.();
              if (viewer?.error) return viewer.error;
              if (viewer && !viewer.ready) return "viewer geometry or tools are still preparing";
              if (Array.from(doc.querySelectorAll('[aria-busy="true"]')).some(isVisibleNode))
                return "iframe output is busy";
              const statusEl = doc.getElementById("status");
              return blockedStatusText(statusEl && statusEl.textContent) ? statusEl.textContent : null;
            } catch (error) {
              // Cross-origin outputs have no inspectable DOM. A failing readiness API on our own
              // output is different: retain its diagnostic instead of accepting a broken capture.
              return error.name === "SecurityError" ? null : String(error.message || error);
            }
          };
          const iframeReady = iframe => !iframeBlocker(iframe);
          /**
           * A GEOMETRY signature of the laid-out output: sizes only, never pixel content.
           *
           * Sizes are what a clip is computed from, so this is exactly the quantity that must stop
           * changing before a shot is taken. Deliberately blind to pixels, so a widget that animates
           * inside a fixed-size canvas -- a meter, a scrolling history, a playhead -- reads as stable
           * and does not stall the capture waiting for motion that never stops.
           */
          const contentSignature = (root) => {
            const outputArea = root.querySelector(".outputArea");
            if (!outputArea) return null;
            const parts = [];
            const push = (el) => {
              const r = el.getBoundingClientRect();
              parts.push(Math.round(r.width) + "x" + Math.round(r.height));
            };
            push(outputArea);
            Array.from(outputArea.querySelectorAll(".disclosure, canvas, svg, img, iframe")).forEach(push);
            parts.push(outputArea.scrollWidth + "/" + outputArea.scrollHeight);
            return parts.join(",");
          };
          /**
           * The status text a READER can actually see, which is the only kind that should hold a shot.
           *
           * Two halves matter equally. The selector must include `[role="status"]` and
           * `[aria-busy="true"]`, because a widget that announces busy-ness the standard ARIA way was
           * invisible to a `.status`/`#status` scan -- that is how the recorded-audio capture shipped
           * as a blur while a "loading waveform" badge sat in the corner of the very same picture. And
           * the visibility filter is not optional: these badges stay in the DOM with `aria-hidden` set
           * once they finish, so matching their text alone would block every audio capture forever.
           */
          const visibleStatusTexts = (outputArea) => {
            const selector = 'svg text, .status, #status, [role="status"], [aria-busy="true"]';
            return Array.from(outputArea.querySelectorAll(selector))
              .filter(isVisibleNode)
              .map((node) => String(node.textContent || "").trim())
              .filter((text) => text.length > 0);
          };
          /** Is this node something a reader can actually see right now? */
          const isVisibleNode = (node) => {
            if (node.getAttribute && node.getAttribute("aria-hidden") === "true") return false;
            const rect = node.getBoundingClientRect ? node.getBoundingClientRect() : null;
            if (rect && rect.width < 1 && rect.height < 1) return false;
            const view = node.ownerDocument && node.ownerDocument.defaultView;
            const style = view && view.getComputedStyle ? view.getComputedStyle(node) : null;
            if (style && (style.display === "none" || style.visibility === "hidden" || style.opacity === "0")) {
              return false;
            }
            return true;
          };
          /** Has the output actually been laid out, as opposed to existing at zero size? */
          const contentLaidOut = (root) => {
            const outputArea = root.querySelector(".outputArea");
            if (!outputArea) return false;
            const areaStyle = getComputedStyle(outputArea);
            if (areaStyle.display === "none" || areaStyle.visibility === "hidden" || areaStyle.opacity === "0") return false;
            // Field deliberately sets the output-area shell's width to zero and lets disclosures
            // overflow it. Measure their content, not that shell (which is not the capture rect).
            // An empty output-area shell is not rendered output. Do not use a minimum clip size:
            // a tiny, populated disclosure is valid; a large empty shell is not.
            const contents = Array.from(outputArea.querySelectorAll(".disclosure-content, .inline-value"));
            if (!contents.some((content) => {
              const rect = content.getBoundingClientRect();
              return isVisibleNode(content) && rect.width > 0 && rect.height > 0 &&
                (content.childElementCount > 0 || String(content.textContent || "").trim().length > 0);
            })) return false;
            const imgs = Array.from(outputArea.querySelectorAll("img"));
            if (imgs.some((img) => !img.complete || img.naturalWidth === 0)) return false;
            return true;
          };
          /**
           * The blocking half of [outputsReady], for a capture whose output is not in a panel.
           *
           * "There is no output area" and "the output area is not finished" are different facts,
           * and only the second should hold a shot. An inline capture must still refuse a panel
           * that is mid-flight -- otherwise declaring `outputs="inline"` would become a way to mute
           * the half-drawn-waveform catch -- but it must not wait for a panel that will never exist.
           */
          const outputsNotBlocked = (root) => {
            if (!root) return false;
            const outputArea = root.querySelector(".outputArea");
            if (!outputArea) return true;
            const iframes = Array.from(outputArea.querySelectorAll("iframe"));
            iframes.forEach(materialiseDeferredFrame);
            if (iframes.some((iframe) => !iframeNavigated(iframe) || !iframeReady(iframe))) return false;
            if (Array.from(outputArea.querySelectorAll('[aria-busy="true"]')).some(isVisibleNode)) return false;
            return !visibleStatusTexts(outputArea).some(blockedStatusText);
          };
          /** Geometry of the whole box, for captures whose content is the editor rather than a panel. */
          const boxSignature = (root) => {
            if (!root) return null;
            const r = root.getBoundingClientRect();
            if (r.width <= 0 || r.height <= 0) return null;
            return Math.round(r.width) + "x" + Math.round(r.height) + "/" + root.scrollWidth + "/" + root.scrollHeight;
          };
          const outputsReady = (root) => {
            if (!root) {
              return false;
            }
            const outputArea = root.querySelector(".outputArea");
            if (!outputArea) {
              return false;
            }
            const iframes = Array.from(outputArea.querySelectorAll("iframe"));
            iframes.forEach(materialiseDeferredFrame);
            if (iframes.some((iframe) => !iframeNavigated(iframe) || !iframeReady(iframe))) {
              return false;
            }
            // An element that declares itself busy blocks on that alone. Text matching cannot
            // distinguish "has not started loading yet" from "has finished", which is exactly how a
            // half-drawn waveform got captured: the badge only appears once the fetch begins, so a
            // check that ran a moment earlier saw nothing to wait for and shot anyway.
            if (Array.from(outputArea.querySelectorAll('[aria-busy="true"]')).some(isVisibleNode)) {
              return false;
            }
            return !visibleStatusTexts(outputArea).some(blockedStatusText);
          };
          return finishBy(request, async () => {
            while (Date.now() < deadline) {
              if (!pageReady()) {
                lastMessage = "Field page is not connected yet";
                await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                continue;
              }
              const box = findBox(request.uid);
              if (!box) {
                lastMessage = `box ${'$'}{request.uid} not found; page=${'$'}{pageDebug()}`;
                await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                continue;
              }
              // What the fence declared this capture's output to be. A panel must be revealed and
              // must hold settled content; inline output lives beside the code and has no panel to
              // wait for, so demanding one could never be satisfied; "none" asserts emptiness.
              const expects = request.expectOutputs || "panel";
              // A panel capture is held to panel content; an inline one only to a panel that exists
              // being un-stuck, plus its own geometry settling; "none" asserts there is nothing.
              const panelKind = expects === "panel";
              const readyFn = panelKind ? outputsReady : outputsNotBlocked;
              const signatureFn = panelKind ? contentSignature : boxSignature;
              const laidOutFn = panelKind ? contentLaidOut : (() => true);
              if (request.openOutputs && expects !== "none") {
                // Reveal before testing geometry: opening disclosures is part of preparation, and
                // waiting on their still-collapsed layout first can never establish readiness.
                await bounded("window.fieldBackdoorPrepareBoxScreenshot", window.fieldBackdoorPrepareBoxScreenshot(request));
                // READINESS IS A PRECONDITION, NOT A GRACE PERIOD. This used to wait
                // SCREENSHOT_OUTPUT_GRACE_MS and then shoot regardless, so a correct "still loading"
                // signal could not stop a capture -- which is how the recorded-audio figure published
                // with a "loading waveform" badge sitting in the corner of the picture. An unready box
                // now drops back to the outer prep loop, which retries until SCREENSHOT_PREP_TIMEOUT_MS
                // and then FAILS naming what blocked it. A capture that cannot be taken correctly is
                // worth more as an error than as a blurred asset nobody re-checks.
                const notReadyBox = findBox(request.uid);
                if (notReadyBox && !readyFn(notReadyBox)) {
                  const area = notReadyBox.querySelector(".outputArea");
                  const blocking = area ? [...visibleStatusTexts(area).filter(blockedStatusText),
                    ...Array.from(area.querySelectorAll("iframe")).map(iframeBlocker).filter(Boolean)] : [];
                  lastMessage = blocking.length
                    ? "output not ready: " + blocking.join(" | ")
                    : "output not ready (an iframe has not navigated or finished loading)";
                  await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                  continue;
                }
                // Ready is not the same as settled. Wait for the GEOMETRY to stop changing before
                // anything is measured or shot, so the clip is computed from finished layout rather
                // than from a container still growing under it.
                const stableDeadline = Math.min(deadline, Date.now() + ${SCREENSHOT_STABLE_TIMEOUT_MS});
                let previousSignature = null;
                let stableSamples = 0;
                while (Date.now() < stableDeadline) {
                  if (!pageReady()) {
                    break;
                  }
                  const currentBox = findBox(request.uid);
                  if (!currentBox) {
                    break;
                  }
                  const signature = signatureFn(currentBox);
                  if (readyFn(currentBox) && laidOutFn(currentBox) && signature !== null && signature === previousSignature) {
                    stableSamples += 1;
                    if (stableSamples >= ${SCREENSHOT_STABLE_SAMPLES}) {
                      break;
                    }
                  } else {
                    stableSamples = 0;
                  }
                  previousSignature = signature;
                  await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                }
                if (stableSamples < ${SCREENSHOT_STABLE_SAMPLES}) {
                  lastMessage = "output has no visible content or its layout did not settle; attach the browser before running the box, or use --no-open-outputs for an intentional handle-only capture";
                  continue;
                }
              }
              await settle(request.openOutputs ? 3 : 1);
              const fn = window.fieldBackdoorPrepareBoxScreenshot;
              if (typeof fn !== "function") {
                lastMessage = "fieldBackdoorPrepareBoxScreenshot not ready";
                await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                continue;
              }
              const prepared = await bounded("window.fieldBackdoorPrepareBoxScreenshot", fn(request));
              const decoded = decode(prepared);
              if (decoded && decoded.success) {
                // The prep may have started a canvas pan (a requestAnimationFrame loop) or a CSS
                // transition on the selection; shooting mid-motion gave plausible, wrong figures, and a
                // second screenshot-box of the same box raced the first one's pan.
                const motionDeadline = Math.min(deadline, Date.now() + 2000);
                const finiteRunning = () => typeof document.getAnimations === "function" &&
                  document.getAnimations().some((a) => {
                    if (a.playState !== "running") return false;
                    const end = a.effect && a.effect.getComputedTiming ? a.effect.getComputedTiming().endTime : Infinity;
                    return Number.isFinite(end);
                  });
                while (Date.now() < motionDeadline) {
                  const panning = typeof window.fieldCanvasMotionActive === "function" && window.fieldCanvasMotionActive();
                  if (!panning && !finiteRunning()) break;
                  await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                }
                await settle(request.openOutputs ? 2 : 1);
                if (!pageReady()) {
                  lastMessage = "Field page disconnected during screenshot prep";
                  await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                  continue;
                }
                return JSON.stringify(decoded);
              }
              const message = decoded && typeof decoded.message === "string"
                ? decoded.message
                : "Box screenshot preparation failed";
              lastMessage = message;
              const transient = message.includes("not found") ||
                message.includes("no geometry") ||
                message.includes("invalid clip");
              if (!transient) {
                return typeof prepared === "string"
                  ? prepared
                  : JSON.stringify({
                      uid: request && request.uid ? request.uid : "",
                      success: false,
                      message
                    });
              }
              await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
            }
            return JSON.stringify({
              uid: request && request.uid ? request.uid : "",
              success: false,
              message: lastMessage
            });
          });
        }
        """.trimIndent(),
        req.toPlaywrightArg(),
        prepWallClockMs(prepTimeoutMs),
        "box screenshot prep"
    ) as? String ?: error("Box screenshot preparation returned a non-string payload")
    return Json.decodeFromString(raw)
}

internal fun requestWindowScreenshot(page: Page, req: WindowScreenshotRequest, prepTimeoutMs: Int = SCREENSHOT_PREP_TIMEOUT_MS): WindowScreenshotResponse {
    val raw = evaluateWithin(
        page,
        """
        async (request) => {
${prepDeadlinesJs(prepTimeoutMs, "window", "null")}
          const findBox = (uid) => {
            const boxes = Array.from((document.body && document.body.getElementsByClassName("box")) || []);
            return boxes.find((element) => {
              const candidate = element.uid || element.getAttribute("uid") || element.getAttribute("data-uid");
              return candidate === uid;
            }) || null;
          };
          const pageReady = () => {
            const currentUrl = String(window.location && window.location.href ? window.location.href : "");
            return !!document.body &&
              !!document.getElementById("overlaycanvas") &&
              !currentUrl.startsWith("about:") &&
              window.fieldClientOpen === true &&
              window.fieldBackdoorDisconnectedOverlayActive !== true &&
              window.fieldBackdoorUiReady === true &&
              typeof window.fieldBackdoorPrepareWindowScreenshot === "function";
          };
          const pageDebug = () => {
            const boxes = Array.from((document.body && document.body.getElementsByClassName("box")) || []);
            return JSON.stringify({
              href: String(window.location && window.location.href ? window.location.href : ""),
              readyState: String(document.readyState || ""),
              fieldClientOpen: window.fieldClientOpen === true,
              disconnectedOverlayActive: window.fieldBackdoorDisconnectedOverlayActive === true,
              uiReady: window.fieldBackdoorUiReady === true,
              currentDocumentFilename: window.currentDocumentFilename || null,
              currentDocumentSessionKey: window.currentDocumentSessionKey || null,
              currentDocumentScratch: window.currentDocumentScratch === true,
              boxCount: boxes.length,
              boxes: boxes.slice(0, 8).map((element) => ({
                uid: element.uid || element.getAttribute("uid") || element.getAttribute("data-uid") || "",
                className: String(element.className || ""),
                text: String(element.textContent || "").trim().slice(0, 80)
              }))
            });
          };
          const decode = (value) => {
            if (typeof value !== "string") {
              return null;
            }
            try {
              return JSON.parse(value);
            } catch (error) {
              return null;
            }
          };
          const blockedStatusText = (value) => {
            const text = String(value || "").trim().toLowerCase();
            if (!text) {
              return false;
            }
            return text.includes("connecting") ||
              text.includes("loading") ||
              text.includes("disconnected") ||
              text.includes("waiting for audio") ||
              text.includes("waiting for state");
          };
          const materialiseDeferredFrame = (iframe) => {
            // A `loading="lazy"` frame outside the viewport never fetches, and its untouched
            // about:blank document reports readyState "complete" -- so it reads as READY while
            // being empty, and the status checks never see the frame's own "connecting..."
            // because about:blank has no #status element. Promote it and let the browser start.
            // Everything after this is the existing readiness logic, which is right once reached.
            if (iframe.getAttribute("loading") === "lazy") {
              iframe.setAttribute("loading", "eager");
              try {
                iframe.scrollIntoView({ block: "center", inline: "nearest" });
              } catch (error) {
                /* scrollIntoView options are advisory */
              }
              const src = iframe.getAttribute("src");
              if (src) {
                iframe.setAttribute("src", src);
              }
            }
          };
          const iframeNavigated = (iframe) => {
            const src = iframe.getAttribute("src");
            if (!src || src === "about:blank") {
              return true;
            }
            try {
              const doc = iframe.contentDocument;
              if (!doc) {
                return true;
              }
              const url = String(doc.URL || "");
              return url !== "" && url !== "about:blank";
            } catch (error) {
              return true;
            }
          };
          const iframeBlocker = (iframe) => {
            try {
              const doc = iframe.contentDocument;
              // Chromium gives a cross-origin frame's contentDocument as null rather than throwing
              // the SecurityError handled below; a same-origin frame always has a document.
              if (!doc) return null;
              if (doc.readyState !== "complete") return "iframe document is still loading";
              // A loaded document can still be waiting for geometry, tool imports or async mount.
              const viewer = iframe.contentWindow.FieldViewer?.captureStatus?.();
              if (viewer?.error) return viewer.error;
              if (viewer && !viewer.ready) return "viewer geometry or tools are still preparing";
              if (Array.from(doc.querySelectorAll('[aria-busy="true"]')).some(isVisibleNode))
                return "iframe output is busy";
              const statusEl = doc.getElementById("status");
              return blockedStatusText(statusEl && statusEl.textContent) ? statusEl.textContent : null;
            } catch (error) {
              // Cross-origin outputs have no inspectable DOM. A failing readiness API on our own
              // output is different: retain its diagnostic instead of accepting a broken capture.
              return error.name === "SecurityError" ? null : String(error.message || error);
            }
          };
          const iframeReady = iframe => !iframeBlocker(iframe);
          /**
           * A GEOMETRY signature of the laid-out output: sizes only, never pixel content.
           *
           * Sizes are what a clip is computed from, so this is exactly the quantity that must stop
           * changing before a shot is taken. Deliberately blind to pixels, so a widget that animates
           * inside a fixed-size canvas -- a meter, a scrolling history, a playhead -- reads as stable
           * and does not stall the capture waiting for motion that never stops.
           */
          const contentSignature = (root) => {
            const outputArea = root.querySelector(".outputArea");
            if (!outputArea) return null;
            const parts = [];
            const push = (el) => {
              const r = el.getBoundingClientRect();
              parts.push(Math.round(r.width) + "x" + Math.round(r.height));
            };
            push(outputArea);
            Array.from(outputArea.querySelectorAll(".disclosure, canvas, svg, img, iframe")).forEach(push);
            parts.push(outputArea.scrollWidth + "/" + outputArea.scrollHeight);
            return parts.join(",");
          };
          /**
           * The status text a READER can actually see, which is the only kind that should hold a shot.
           *
           * Two halves matter equally. The selector must include `[role="status"]` and
           * `[aria-busy="true"]`, because a widget that announces busy-ness the standard ARIA way was
           * invisible to a `.status`/`#status` scan -- that is how the recorded-audio capture shipped
           * as a blur while a "loading waveform" badge sat in the corner of the very same picture. And
           * the visibility filter is not optional: these badges stay in the DOM with `aria-hidden` set
           * once they finish, so matching their text alone would block every audio capture forever.
           */
          const visibleStatusTexts = (outputArea) => {
            const selector = 'svg text, .status, #status, [role="status"], [aria-busy="true"]';
            return Array.from(outputArea.querySelectorAll(selector))
              .filter(isVisibleNode)
              .map((node) => String(node.textContent || "").trim())
              .filter((text) => text.length > 0);
          };
          /** Is this node something a reader can actually see right now? */
          const isVisibleNode = (node) => {
            if (node.getAttribute && node.getAttribute("aria-hidden") === "true") return false;
            const rect = node.getBoundingClientRect ? node.getBoundingClientRect() : null;
            if (rect && rect.width < 1 && rect.height < 1) return false;
            const view = node.ownerDocument && node.ownerDocument.defaultView;
            const style = view && view.getComputedStyle ? view.getComputedStyle(node) : null;
            if (style && (style.display === "none" || style.visibility === "hidden" || style.opacity === "0")) {
              return false;
            }
            return true;
          };
          /** Has the output actually been laid out, as opposed to existing at zero size? */
          const contentLaidOut = (root) => {
            const outputArea = root.querySelector(".outputArea");
            if (!outputArea) return false;
            const areaStyle = getComputedStyle(outputArea);
            if (areaStyle.display === "none" || areaStyle.visibility === "hidden" || areaStyle.opacity === "0") return false;
            // The zero-width output shell intentionally overflows; disclosure content owns geometry.
            const contents = Array.from(outputArea.querySelectorAll(".disclosure-content, .inline-value"));
            if (!contents.some((content) => {
              const rect = content.getBoundingClientRect();
              return isVisibleNode(content) && rect.width > 0 && rect.height > 0 &&
                (content.childElementCount > 0 || String(content.textContent || "").trim().length > 0);
            })) return false;
            const imgs = Array.from(outputArea.querySelectorAll("img"));
            if (imgs.some((img) => !img.complete || img.naturalWidth === 0)) return false;
            return true;
          };
          /**
           * The blocking half of [outputsReady], for a capture whose output is not in a panel.
           *
           * "There is no output area" and "the output area is not finished" are different facts,
           * and only the second should hold a shot. An inline capture must still refuse a panel
           * that is mid-flight -- otherwise declaring `outputs="inline"` would become a way to mute
           * the half-drawn-waveform catch -- but it must not wait for a panel that will never exist.
           */
          const outputsNotBlocked = (root) => {
            if (!root) return false;
            const outputArea = root.querySelector(".outputArea");
            if (!outputArea) return true;
            const iframes = Array.from(outputArea.querySelectorAll("iframe"));
            iframes.forEach(materialiseDeferredFrame);
            if (iframes.some((iframe) => !iframeNavigated(iframe) || !iframeReady(iframe))) return false;
            if (Array.from(outputArea.querySelectorAll('[aria-busy="true"]')).some(isVisibleNode)) return false;
            return !visibleStatusTexts(outputArea).some(blockedStatusText);
          };
          /** Geometry of the whole box, for captures whose content is the editor rather than a panel. */
          const boxSignature = (root) => {
            if (!root) return null;
            const r = root.getBoundingClientRect();
            if (r.width <= 0 || r.height <= 0) return null;
            return Math.round(r.width) + "x" + Math.round(r.height) + "/" + root.scrollWidth + "/" + root.scrollHeight;
          };
          const outputsReady = (root) => {
            if (!root) {
              return false;
            }
            const outputArea = root.querySelector(".outputArea");
            if (!outputArea) {
              return false;
            }
            const iframes = Array.from(outputArea.querySelectorAll("iframe"));
            iframes.forEach(materialiseDeferredFrame);
            if (iframes.some((iframe) => !iframeNavigated(iframe) || !iframeReady(iframe))) {
              return false;
            }
            // An element that declares itself busy blocks on that alone. Text matching cannot
            // distinguish "has not started loading yet" from "has finished", which is exactly how a
            // half-drawn waveform got captured: the badge only appears once the fetch begins, so a
            // check that ran a moment earlier saw nothing to wait for and shot anyway.
            if (Array.from(outputArea.querySelectorAll('[aria-busy="true"]')).some(isVisibleNode)) {
              return false;
            }
            return !visibleStatusTexts(outputArea).some(blockedStatusText);
          };
          if (request.showEditor && !request.uid) {
            return JSON.stringify({
              uid: null,
              success: false,
              message: "showEditor requires a target box"
            });
          }
          return finishBy(request, async () => {
            while (Date.now() < deadline) {
              if (!pageReady()) {
                lastMessage = "Field page is not connected yet";
                await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                continue;
              }
              if (request.uid) {
                const box = findBox(request.uid);
                if (!box) {
                  lastMessage = `box ${'$'}{request.uid} not found; page=${'$'}{pageDebug()}`;
                  await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                  continue;
                }
                const expects = request.expectOutputs || "panel";
                const panelKind = expects === "panel";
                const readyFn = panelKind ? outputsReady : outputsNotBlocked;
                const signatureFn = panelKind ? contentSignature : boxSignature;
                const laidOutFn = panelKind ? contentLaidOut : (() => true);
                if (request.openOutputs && expects !== "none") {
                  await bounded("window.fieldBackdoorPrepareWindowScreenshot", window.fieldBackdoorPrepareWindowScreenshot(request));
                  const currentBox = findBox(request.uid);
                  if (!currentBox || !readyFn(currentBox)) {
                    const area = currentBox?.querySelector(".outputArea");
                    const blocking = area ? Array.from(area.querySelectorAll("iframe")).map(iframeBlocker).filter(Boolean) : [];
                    lastMessage = blocking.length ? "output not ready: " + blocking.join(" | ")
                      : "output not ready (missing, busy, or an iframe has not finished loading)";
                    await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                    continue;
                  }
                  // Ready is not settled -- see the box path. Wait for geometry to stop moving.
                  const stableDeadline = Math.min(deadline, Date.now() + ${SCREENSHOT_STABLE_TIMEOUT_MS});
                  let previousSignature = null;
                  let stableSamples = 0;
                  while (Date.now() < stableDeadline) {
                    if (!pageReady()) {
                      break;
                    }
                    const currentBox = findBox(request.uid);
                    if (!currentBox) {
                      break;
                    }
                    const signature = signatureFn(currentBox);
                    if (readyFn(currentBox) && laidOutFn(currentBox) && signature !== null && signature === previousSignature) {
                      stableSamples += 1;
                      if (stableSamples >= ${SCREENSHOT_STABLE_SAMPLES}) {
                        break;
                      }
                    } else {
                      stableSamples = 0;
                    }
                    previousSignature = signature;
                    await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                  }
                  if (stableSamples < ${SCREENSHOT_STABLE_SAMPLES}) {
                    lastMessage = "output has no visible content or its layout did not settle; attach the browser before running the box, or omit --open-outputs for an editor-only capture";
                    continue;
                  }
                }
              }
              await settle(request.openOutputs || request.showEditor ? 5 : 1);
              const fn = window.fieldBackdoorPrepareWindowScreenshot;
              if (typeof fn !== "function") {
                lastMessage = "fieldBackdoorPrepareWindowScreenshot not ready";
                await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                continue;
              }
              const prepared = await bounded("window.fieldBackdoorPrepareWindowScreenshot", fn(request));
              const decoded = decode(prepared);
              if (decoded && decoded.success) {
                // The prep may have started a canvas pan (a requestAnimationFrame loop) or a CSS
                // transition on the selection; shooting mid-motion gave plausible, wrong figures, and a
                // second screenshot-box of the same box raced the first one's pan.
                const motionDeadline = Math.min(deadline, Date.now() + 2000);
                const finiteRunning = () => typeof document.getAnimations === "function" &&
                  document.getAnimations().some((a) => {
                    if (a.playState !== "running") return false;
                    const end = a.effect && a.effect.getComputedTiming ? a.effect.getComputedTiming().endTime : Infinity;
                    return Number.isFinite(end);
                  });
                while (Date.now() < motionDeadline) {
                  const panning = typeof window.fieldCanvasMotionActive === "function" && window.fieldCanvasMotionActive();
                  if (!panning && !finiteRunning()) break;
                  await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                }
                await settle(request.openOutputs || request.showEditor ? 3 : 1);
                if (!pageReady()) {
                  lastMessage = "Field page disconnected during screenshot prep";
                  await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
                  continue;
                }
                return prepared;
              }
              const message = decoded && typeof decoded.message === "string"
                ? decoded.message
                : "Window screenshot preparation failed";
              lastMessage = message;
              const transient = message.includes("not found") ||
                message.includes("not visible") ||
                message.includes("not synced yet") ||
                message.includes("no geometry") ||
                message.includes("invalid clip");
              if (!transient) {
                return typeof prepared === "string"
                  ? prepared
                  : JSON.stringify({
                      uid: request && request.uid ? request.uid : null,
                      success: false,
                      message
                    });
              }
              await sleep(${SCREENSHOT_POLL_INTERVAL_MS});
            }
            return JSON.stringify({
              uid: request && request.uid ? request.uid : null,
              success: false,
              message: lastMessage
            });
          });
        }
        """.trimIndent(),
        req.toPlaywrightArg(),
        prepWallClockMs(prepTimeoutMs),
        "window screenshot prep"
    ) as? String ?: error("Window screenshot preparation returned a non-string payload")
    return Json.decodeFromString(raw)
}

suspend fun Box.screenshot(
    fn: String,
    padding: Double = 12.0,
    panIntoView: Boolean = true,
    hideMonaco: Boolean = true,
    openOutputs: Boolean = false
): Boolean {
    val page = globalPlaywriteContext ?: run {
        lprintln("warning,screenshot", "Playwright is not active; cannot screenshot ${id}")
        return false
    }

    val response = runCatching {
        requestBoxScreenshot(
            page,
            BoxScreenshotRequest(
                uid = id,
                padding = padding,
                panIntoView = panIntoView,
                hideMonaco = hideMonaco,
                openOutputs = openOutputs
            )
        )
    }.getOrElse {
        lprintln("warning,screenshot", "Timed out waiting for screenshot prep on ${id}: ${it.message}")
        return false
    }

    val clip = response.clip
    if (!response.success || clip == null) {
        lprintln("warning,screenshot", "Screenshot prep failed for ${id}: ${response.message}")
        return false
    }

    val outputPath = Path.of(fn)
    outputPath.parent?.let { Files.createDirectories(it) }

    return runCatching {
        page.screenshot(
            Page.ScreenshotOptions()
                .setPath(outputPath)
                .setClip(Clip(clip.x, clip.y, clip.w, clip.h))
        )
        postProcessScreenshot(outputPath)
        true
    }.onFailure {
        lprintln("warning,screenshot", "Playwright screenshot failed for ${id}: ${it.message}")
    }.getOrElse { false }
}

private fun failedAgentScreenshot(
    info: SessionInformation,
    kind: String,
    path: String,
    uid: String? = null,
    message: String
) = AgentScreenshotResponse(
    ok = false,
    kind = kind,
    path = path,
    uid = uid,
    documentName = info.documentName,
    scratch = info.ephemeral,
    sessionKey = info.filename,
    message = message
)

suspend fun captureWindowScreenshot(info: SessionInformation, request: AgentWindowScreenshot): AgentScreenshotResponse {
    val kind = if (request.editorOnly) "editor" else "window"
    val page = globalPlaywriteContext ?: return failedAgentScreenshot(
        info = info,
        kind = kind,
        path = request.path,
        uid = request.uid,
        message = "Playwright is not active"
    )

    val response = runCatching {
        requestWindowScreenshot(
            page,
            WindowScreenshotRequest(
                uid = request.uid,
                property = request.property,
                panIntoView = request.panIntoView,
                showEditor = request.showEditor,
                openOutputs = request.openOutputs,
                expectOutputs = request.expectOutputs,
                editorOnly = request.editorOnly,
                padding = request.padding,
                waitMs = request.waitMs,
                preserveSelection = request.preserveSelection,
                includeNotifications = request.includeNotifications
            )
        )
    }.getOrElse {
        lprintln("warning,screenshot", "Timed out during $kind screenshot prep for ${request.uid ?: "<viewport>"}: ${it.message}")
        return failedAgentScreenshot(
            info = info,
            kind = kind,
            path = request.path,
            uid = request.uid,
            message = "Timed out waiting for window screenshot prep: ${it.message}"
        )
    }

    if (!response.success) {
        return failedAgentScreenshot(
            info = info,
            kind = kind,
            path = request.path,
            uid = request.uid,
            message = response.message
        )
    }

    val clip = response.clip
    if (request.editorOnly && clip == null) {
        return failedAgentScreenshot(
            info = info,
            kind = kind,
            path = request.path,
            uid = request.uid,
            message = "Editor screenshot prep did not return a clip"
        )
    }

    if (request.waitMs > 0.0) {
        page.waitForTimeout(request.waitMs)
    }

    val outputPath = Path.of(request.path)
    outputPath.parent?.let { Files.createDirectories(it) }

    return runCatching {
        val options = Page.ScreenshotOptions()
            .setPath(outputPath)
            .setTimeout(PLAYWRIGHT_SCREENSHOT_TIMEOUT_MS)
        if (clip != null) {
            options.setClip(Clip(clip.x, clip.y, clip.w, clip.h))
        }
        page.screenshot(options)
        restoreCaretBlinkAfterCapture(page)
        postProcessScreenshot(outputPath)
        AgentScreenshotResponse(
            ok = true,
            kind = kind,
            path = outputPath.toString(),
            uid = request.uid,
            documentName = info.documentName,
            scratch = info.ephemeral,
            sessionKey = info.filename,
            clip = clip,
            viewport = response.viewport
        )
    }.onFailure {
        lprintln("warning,screenshot", "Window screenshot failed for ${request.path}: ${it.message}")
    }.getOrElse {
        failedAgentScreenshot(
            info = info,
            kind = kind,
            path = outputPath.toString(),
            uid = request.uid,
            message = it.message ?: "Playwright screenshot failed"
        )
    }
}

suspend fun openEditorForCapture(info: SessionInformation, request: AgentOpenEditorRequest): AgentOpenEditorResponse {
    val page = globalPlaywriteContext ?: return AgentOpenEditorResponse(
        ok = false,
        uid = request.uid,
        property = request.property,
        documentName = info.documentName,
        scratch = info.ephemeral,
        sessionKey = info.filename,
        message = "Playwright is not active"
    )

    val response = runCatching {
        requestWindowScreenshot(
            page,
            WindowScreenshotRequest(
                uid = request.uid,
                property = request.property,
                panIntoView = request.panIntoView,
                showEditor = true,
                openOutputs = request.openOutputs,
                editorOnly = false,
                padding = request.padding
            )
        )
    }.getOrElse {
        return AgentOpenEditorResponse(
            ok = false,
            uid = request.uid,
            property = request.property,
            documentName = info.documentName,
            scratch = info.ephemeral,
            sessionKey = info.filename,
            message = "Timed out waiting for editor prep: ${it.message}"
        )
    }

    return AgentOpenEditorResponse(
        ok = response.success,
        uid = request.uid,
        property = request.property,
        documentName = info.documentName,
        scratch = info.ephemeral,
        sessionKey = info.filename,
        message = response.message
    )
}

suspend fun captureBoxScreenshot(info: SessionInformation, request: AgentBoxScreenshot): AgentScreenshotResponse {
    val page = globalPlaywriteContext ?: return failedAgentScreenshot(
        info = info,
        kind = "box",
        path = request.path,
        uid = request.uid,
        message = "Playwright is not active"
    )

    val response = runCatching {
        requestBoxScreenshot(
            page,
            BoxScreenshotRequest(
                uid = request.uid,
                padding = request.padding,
                panIntoView = request.panIntoView,
                hideMonaco = true,
                openOutputs = request.openOutputs,
                expectOutputs = request.expectOutputs,
                preserveSelection = request.preserveSelection,
                includeNotifications = request.includeNotifications,
                openDetails = request.openDetails
            )
        )
    }.getOrElse {
        lprintln("warning,screenshot", "Timed out during box screenshot prep for ${request.uid}: ${it.message}")
        return failedAgentScreenshot(
            info = info,
            kind = "box",
            path = request.path,
            uid = request.uid,
            message = "Timed out waiting for box screenshot prep: ${it.message}"
        )
    }

    val clip = response.clip
    if (!response.success || clip == null) {
        return failedAgentScreenshot(
            info = info,
            kind = "box",
            path = request.path,
            uid = request.uid,
            message = response.message.ifEmpty { "Screenshot prep failed for ${request.uid}" }
        )
    }

    val outputPath = Path.of(request.path)
    outputPath.parent?.let { Files.createDirectories(it) }

    return runCatching {
        val scale = request.deviceScaleFactor
        if (scale != null) {
            captureClipAtScale(page, outputPath, Clip(clip.x, clip.y, clip.w, clip.h), scale)
        } else {
            page.screenshot(
                Page.ScreenshotOptions()
                    .setPath(outputPath)
                    .setTimeout(PLAYWRIGHT_SCREENSHOT_TIMEOUT_MS)
                    .setClip(Clip(clip.x, clip.y, clip.w, clip.h))
            )
        }
        postProcessScreenshot(outputPath)
        AgentScreenshotResponse(
            ok = true,
            kind = "box",
            path = outputPath.toString(),
            uid = request.uid,
            documentName = info.documentName,
            scratch = info.ephemeral,
            sessionKey = info.filename,
            clip = clip,
            viewport = response.viewport
        )
    }.onFailure {
        lprintln("warning,screenshot", "Box screenshot failed for ${request.uid}: ${it.message}")
    }.getOrElse {
        failedAgentScreenshot(
            info = info,
            kind = "box",
            path = outputPath.toString(),
            uid = request.uid,
            message = it.message ?: "Playwright screenshot failed"
        )
    }
}

/**
 * A clipped screenshot at [scale] device pixels per CSS pixel rather than the page's own.
 *
 * Playwright fixes the scale per browser context, and overriding the device metrics from a second
 * CDP session does not reach Playwright's own screenshot (and clearing it afterwards left the page
 * at a scale of 1). So this asks Chromium directly: `Page.captureScreenshot` with a clip whose
 * `scale` is output pixels per CSS pixel, which Chromium rasterises at that density rather than
 * enlarging the page's pixels. The layout is untouched; the clip is the same CSS rectangle.
 */
private fun captureClipAtScale(page: Page, outputPath: Path, clip: Clip, scale: Double) {
    require(scale.isFinite() && scale >= 1.0 && scale <= 4.0) { "deviceScaleFactor $scale is outside 1..4" }
    val cdp = page.context().newCDPSession(page)
    try {
        val params = com.google.gson.JsonObject().apply {
            addProperty("format", "png")
            addProperty("captureBeyondViewport", false)
            add("clip", com.google.gson.JsonObject().apply {
                addProperty("x", clip.x)
                addProperty("y", clip.y)
                addProperty("width", clip.width)
                addProperty("height", clip.height)
                // In output pixels per CSS pixel, whatever the page's own density.
                addProperty("scale", scale)
            })
        }
        val reply = cdp.send("Page.captureScreenshot", params)
        val data = reply.get("data")?.asString ?: error("Page.captureScreenshot returned no data")
        Files.write(outputPath, java.util.Base64.getDecoder().decode(data))
    } finally {
        runCatching { cdp.detach() }
    }
}

// ---------------------------------------------------------------------------
// Video recording via CDP screencast → ffmpeg H.264 MP4
// ---------------------------------------------------------------------------

private const val VIDEO_POLL_INTERVAL_MS = 10L
private const val VIDEO_MAX_DIMENSION = 1920

private fun failedAgentVideo(
    info: SessionInformation,
    kind: String,
    path: String,
    uid: String? = null,
    message: String,
) = AgentVideoResponse(
    ok = false,
    kind = kind,
    path = path,
    uid = uid,
    documentName = info.documentName,
    scratch = info.ephemeral,
    sessionKey = info.filename,
    message = message
)

/**
 * Record a window-level video (full page or editor-only clip)
 * using CDP Page.startScreencast, then encode the JPEG frames
 * to an H.264 MP4 via ffmpeg.
 */
suspend fun captureWindowVideo(info: SessionInformation, request: AgentWindowVideo): AgentVideoResponse {
    val kind = if (request.editorOnly) "editor" else "window"
    val page = globalPlaywriteContext ?: return failedAgentVideo(
        info = info, kind = kind, path = request.path, uid = request.uid,
        message = "Playwright is not active"
    )

    // Prepare the view (select box, open editor, pan, etc.) using the same
    // prep logic as screenshots.
    val prepResponse = runCatching {
        requestWindowScreenshot(
            page,
            WindowScreenshotRequest(
                uid = request.uid,
                property = request.property,
                panIntoView = request.panIntoView,
                showEditor = request.showEditor,
                openOutputs = request.openOutputs,
                expectOutputs = request.expectOutputs,
                editorOnly = request.editorOnly,
                padding = request.padding
            )
        )
    }.getOrElse {
        return failedAgentVideo(
            info = info, kind = kind, path = request.path, uid = request.uid,
            message = "Timed out waiting for video prep: ${it.message}"
        )
    }

    if (!prepResponse.success) {
        return failedAgentVideo(
            info = info, kind = kind, path = request.path, uid = request.uid,
            message = prepResponse.message
        )
    }

    val clip = if (request.frameSynchronous && request.editorOnly) {
        // A content-trimmed Monaco clip changes height as output view-zones arrive. Measuring it
        // after the warm-up run therefore makes the movie geometry depend on websocket/compiler
        // timing even when every simulated frame is identical. Frame-synchronous editor movies
        // use the fixed screenshot-layout container instead; changing output can change pixels,
        // but it cannot change the raster dimensions or crop between runs.
        withContext(playwrightDispatcher) {
            stableEditorVideoClip(page, request.padding)
        } ?: prepResponse.clip
    } else {
        prepResponse.clip
    }
    if (request.editorOnly && clip == null) {
        return failedAgentVideo(
            info = info, kind = kind, path = request.path, uid = request.uid,
            message = "Editor video prep did not return a clip"
        )
    }

    val outputPath = Path.of(request.path)
    outputPath.parent?.let { Files.createDirectories(it) }

    return runCatching {
        val result = if (request.frameSynchronous) {
            recordFrameSynchronousToMp4(
                info = info,
                page = page,
                outputPath = outputPath,
                clip = clip,
                durationSec = request.durationSec,
                fps = request.fps,
                visibleOutputUid = request.uid.takeIf { request.openOutputs && !request.editorOnly },
                trimEditorToContent = request.editorOnly,
                prepare = videoCapturePreparation(
                    info = info,
                    page = page,
                    uid = request.uid,
                    property = request.property,
                    restartTarget = request.restartTarget
                )
            )
        } else {
            if (request.restartTarget) restartForRealTimeCapture(info, page, request.uid, request.property)
            recordScreencastToMp4(
                page = page,
                outputPath = outputPath,
                clip = clip,
                durationSec = request.durationSec,
                fps = request.fps
            )
        }
        AgentVideoResponse(
            ok = true,
            kind = kind,
            path = outputPath.toString(),
            uid = request.uid,
            documentName = info.documentName,
            scratch = info.ephemeral,
            sessionKey = info.filename,
            durationSec = request.durationSec,
            frameCount = result.frameCount,
            clip = clip,
            viewport = prepResponse.viewport
        )
    }.onFailure {
        lprintln("warning,video", "Window video failed for ${request.path}: ${it.videoFailureDescription()}")
        it.printStackTrace()
    }.getOrElse {
        failedAgentVideo(
            info = info, kind = kind, path = outputPath.toString(), uid = request.uid,
            message = it.videoFailureDescription()
        )
    }
}

/**
 * Record a box-level video (clipped to the box region).
 */
suspend fun captureBoxVideo(info: SessionInformation, request: AgentBoxVideo): AgentVideoResponse {
    val page = globalPlaywriteContext ?: return failedAgentVideo(
        info = info, kind = "box", path = request.path, uid = request.uid,
        message = "Playwright is not active"
    )

    val prepResponse = runCatching {
        requestBoxScreenshot(
            page,
            BoxScreenshotRequest(
                uid = request.uid,
                padding = request.padding,
                panIntoView = request.panIntoView,
                hideMonaco = true,
                openOutputs = request.openOutputs
            )
        )
    }.getOrElse {
        return failedAgentVideo(
            info = info, kind = "box", path = request.path, uid = request.uid,
            message = "Timed out waiting for box video prep: ${it.message}"
        )
    }

    val clip = prepResponse.clip
    if (!prepResponse.success || clip == null) {
        return failedAgentVideo(
            info = info, kind = "box", path = request.path, uid = request.uid,
            message = prepResponse.message.ifEmpty { "Video prep failed for ${request.uid}" }
        )
    }

    val outputPath = Path.of(request.path)
    outputPath.parent?.let { Files.createDirectories(it) }

    return runCatching {
        val result = if (request.frameSynchronous) {
            recordFrameSynchronousToMp4(
                info = info,
                page = page,
                outputPath = outputPath,
                clip = clip,
                durationSec = request.durationSec,
                fps = request.fps,
                visibleOutputUid = request.uid.takeIf { request.openOutputs },
                prepare = videoCapturePreparation(
                    info = info,
                    page = page,
                    uid = request.uid,
                    property = request.property,
                    restartTarget = request.restartTarget
                )
            )
        } else {
            if (request.restartTarget) restartForRealTimeCapture(info, page, request.uid, request.property)
            recordScreencastToMp4(
                page = page,
                outputPath = outputPath,
                clip = clip,
                durationSec = request.durationSec,
                fps = request.fps
            )
        }
        AgentVideoResponse(
            ok = true,
            kind = "box",
            path = outputPath.toString(),
            uid = request.uid,
            documentName = info.documentName,
            scratch = info.ephemeral,
            sessionKey = info.filename,
            durationSec = request.durationSec,
            frameCount = result.frameCount,
            clip = clip,
            viewport = prepResponse.viewport
        )
    }.onFailure {
        lprintln("warning,video", "Box video failed for ${request.uid}: ${it.videoFailureDescription()}")
        it.printStackTrace()
    }.getOrElse {
        failedAgentVideo(
            info = info, kind = "box", path = outputPath.toString(), uid = request.uid,
            message = it.videoFailureDescription()
        )
    }
}

/**
 * A failed video capture named so a docs build can act on it.
 *
 * `it.message` alone is not enough, and on 2026-08-21 that cost a nightly CI docs build its
 * diagnosis: `animated_rose.mp4` failed and the only trace anywhere — server log, post-mortem and
 * the `record-box` command result — was `Box video failed for 7377f8d9-...: null`, because the
 * throwable's message was null and both the log line and the response fell back to a constant. An
 * exception with no message is common (NPE, cancellation, several Playwright faults) and is exactly
 * the case where the *type* is the whole signal, so keep it. The cause chain matters for the same
 * reason: a Playwright timeout wrapped in a runtime exception says something different from an
 * `IllegalStateException` about frame counts.
 */
private fun Throwable.videoFailureDescription(): String {
    val chain = generateSequence(this) { previous -> previous.cause.takeIf { it !== previous } }
        .take(4)
        .joinToString(" <- ") { link ->
            val name = link::class.simpleName ?: link::class.java.name
            link.message?.takeIf { it.isNotBlank() }?.let { "$name: $it" } ?: name
        }
    return "Video recording failed ($chain)"
}

private data class ScreencastResult(val frameCount: Int)

private fun stableEditorVideoClip(page: Page, padding: Double): Rect? {
    val raw = page.evaluate(
        """
        padding => {
          const element = document.querySelector('.monaco-editor-container');
          if (!element) return null;
          const rect = element.getBoundingClientRect();
          if (rect.width <= 0 || rect.height <= 0) return null;
          const pad = Math.max(0, Number(padding) || 0);
          const viewportLeft = window.scrollX;
          const viewportTop = window.scrollY;
          const viewportRight = viewportLeft + window.innerWidth;
          const viewportBottom = viewportTop + window.innerHeight;
          const left = Math.max(viewportLeft, rect.left + window.scrollX - pad);
          const top = Math.max(viewportTop, rect.top + window.scrollY - pad);
          const right = Math.min(viewportRight, rect.right + window.scrollX + pad);
          const bottom = Math.min(viewportBottom, rect.bottom + window.scrollY + pad);
          if (right <= left || bottom <= top) return null;
          return { x: left, y: top, w: right - left, h: bottom - top };
        }
        """.trimIndent(),
        padding
    )
    val map = raw as? Map<*, *> ?: return null
    return Rect(
        x = (map["x"] as? Number)?.toDouble() ?: return null,
        y = (map["y"] as? Number)?.toDouble() ?: return null,
        w = (map["w"] as? Number)?.toDouble() ?: return null,
        h = (map["h"] as? Number)?.toDouble() ?: return null,
    )
}

private data class FrameCaptureGate(
    val ready: () -> Boolean,
    val resetAtFirstBoundary: suspend () -> Unit = {},
    /** What [ready] is actually looking at, sampled for the readiness-timeout message. */
    val describe: () -> String = { "" },
    /** What the output area held when the preparation run stopped ([outputMarkup]), or null if it was not restarted. */
    val oldOutput: String? = null,
)

internal fun videoFrameCount(durationSec: Double, fps: Int): Int =
    maxOf(1, kotlin.math.ceil(durationSec * fps.coerceAtLeast(1)).toInt())

internal data class VideoOutputCaptureState(
    val boxFound: Boolean,
    val outputAreaFound: Boolean,
    val disclosureCount: Int,
    val openDisclosureCount: Int,
    val nonEmptyContentCount: Int,
    val imageCount: Int,
    val failedImageCount: Int,
)

internal fun videoOutputCaptureProblem(state: VideoOutputCaptureState): String? = when {
    !state.boxFound -> "the box is absent from the page"
    !state.outputAreaFound -> "the box has no output area"
    state.disclosureCount == 0 -> "the output area has no disclosures"
    state.openDisclosureCount == 0 -> "every output disclosure is closed"
    state.nonEmptyContentCount == 0 -> "every open output disclosure is empty"
    state.failedImageCount > 0 -> "${state.failedImageCount} of ${state.imageCount} output images failed to decode"
    else -> null
}

private fun videoOutputCaptureState(raw: Any?): VideoOutputCaptureState {
    val map = raw as? Map<*, *>
        ?: throw IllegalStateException("Browser returned no output-capture state")
    return VideoOutputCaptureState(
        boxFound = map["boxFound"] as? Boolean ?: false,
        outputAreaFound = map["outputAreaFound"] as? Boolean ?: false,
        disclosureCount = (map["disclosureCount"] as? Number)?.toInt() ?: 0,
        openDisclosureCount = (map["openDisclosureCount"] as? Number)?.toInt() ?: 0,
        nonEmptyContentCount = (map["nonEmptyContentCount"] as? Number)?.toInt() ?: 0,
        imageCount = (map["imageCount"] as? Number)?.toInt() ?: 0,
        failedImageCount = (map["failedImageCount"] as? Number)?.toInt() ?: 0,
    )
}

private fun visibleVideoOutputReady(page: Page, uid: String): Boolean {
    val raw = page.evaluate(
        """async uid => {
            const boxes = Array.from(document.getElementsByClassName('box'));
            const box = boxes.find(candidate => candidate.uid === uid);
            if (!box) return {
                boxFound: false, outputAreaFound: false, disclosureCount: 0,
                openDisclosureCount: 0, nonEmptyContentCount: 0,
                imageCount: 0, failedImageCount: 0
            };
            const outputArea = box.querySelector('.outputArea');
            if (!outputArea) return {
                boxFound: true, outputAreaFound: false, disclosureCount: 0,
                openDisclosureCount: 0, nonEmptyContentCount: 0,
                imageCount: 0, failedImageCount: 0
            };
            const disclosures = Array.from(outputArea.querySelectorAll('.disclosure'))
                .filter(disclosure => disclosure.__disclosureId !== 'nested');
            const visibleContent = disclosures
                .map(disclosure => disclosure.querySelector('.disclosure-content'))
                .filter(content => {
                    if (!content) return false;
                    const style = getComputedStyle(content);
                    const rect = content.getBoundingClientRect();
                    return style.display !== 'none' && style.visibility !== 'hidden' &&
                        Number(style.opacity || 1) > 0 && rect.width > 0 && rect.height > 0;
                });
            const images = visibleContent.flatMap(content => Array.from(content.querySelectorAll('img')));
            let failedImageCount = 0;
            await Promise.all(images.map(async image => {
                try {
                    if (typeof image.decode === 'function') {
                        await image.decode();
                    } else if (!image.complete) {
                        await new Promise((resolve, reject) => {
                            image.addEventListener('load', resolve, { once: true });
                            image.addEventListener('error', reject, { once: true });
                        });
                    }
                    if (!image.complete || image.naturalWidth <= 0 || image.naturalHeight <= 0) {
                        throw new Error('image has no decoded dimensions');
                    }
                } catch (_) {
                    failedImageCount += 1;
                }
            }));
            const nonEmptyContentCount = visibleContent.filter(content =>
                content.childElementCount > 0 || (content.textContent || '').trim().length > 0
            ).length;
            return {
                boxFound: true,
                outputAreaFound: true,
                disclosureCount: disclosures.length,
                openDisclosureCount: visibleContent.length,
                nonEmptyContentCount,
                imageCount: images.length,
                failedImageCount
            };
        }""".trimIndent(),
        uid
    )
    val state = videoOutputCaptureState(raw)
    val problem = videoOutputCaptureProblem(state) ?: return true

    // Some renderers enqueue their first display result only after a later GPU/runloop boundary.
    // An open, empty disclosure is therefore a valid short lead-in; the recorder still takes that
    // frame and advances virtual time, then requires visible content somewhere in the completed
    // clip. Missing/closed output is structural and fails immediately.
    val awaitingFirstContent = state.boxFound && state.outputAreaFound &&
        state.disclosureCount > 0 && state.openDisclosureCount > 0 &&
        state.nonEmptyContentCount == 0 && state.failedImageCount == 0
    if (awaitingFirstContent) return false

    throw IllegalStateException(
        "Frame-synchronous capture expected visible output for box $uid, but $problem " +
            "(disclosures=${state.disclosureCount}, open=${state.openDisclosureCount}, " +
            "nonEmpty=${state.nonEmptyContentCount}, images=${state.imageCount}, " +
            "failedImages=${state.failedImageCount})"
    )
}

private suspend fun clearVideoPresentation(
    info: SessionInformation,
    page: Page,
    uid: String?,
    clearOutputContents: Boolean = true,
) {
    uid?.let(info.boxes::get)?._fieldProbe?.resetFrameSynchronousCapture()
    withContext(playwrightDispatcher) {
        // A launch can enter its first frame after sending println/marker output but before the
        // browser has handled that websocket message. Clear only after all pre-boundary output
        // has crossed the browser paint ACK, or it can arrive just after the clear and move the
        // first visible output to a host-load-dependent movie frame.
        withTimeout(30_000) {
            while (!info.outputsDelivered()) delay(1)
        }
        page.evaluate(
            """request => {
                const uid = request.uid;
                const clear = window.clearEditorOutputsForBox;
                if (uid && typeof clear === 'function') clear(uid);
                if (request.clearOutputContents) {
                    const clearDisplays = window.clearOutputAreaContentsForBox;
                    if (uid && typeof clearDisplays !== 'function') {
                        throw new Error('clearOutputAreaContentsForBox is unavailable');
                    }
                    if (uid) clearDisplays(uid);
                }
                const refreshMarkers = window.refreshMarkerDecorations;
                if (typeof refreshMarkers === 'function') refreshMarkers();
            }""".trimIndent(),
            mapOf("uid" to uid, "clearOutputContents" to clearOutputContents)
        )
        awaitPaintedFrames(page, "docs video: painting the cleared presentation of box $uid")
    }
}

/**
 * How long a docs video capture waits for the page to paint before failing the capture.
 *
 * Generous for a heavy WebGL scene, whose frame can take seconds, but finite: the frame loop of
 * [recordFrameSynchronousToMp4] holds both the Field runloop and the one "afield-playwright" thread
 * while it waits.
 */
private const val VIDEO_PAINT_TIMEOUT_MS = 15_000

/**
 * Wait until the page has painted the state already in its DOM: two animation frames, since the
 * first callback runs before that frame's paint and the second after it.
 *
 * requestAnimationFrame never fires on a page that is not rendering, and a bare `page.evaluate` of
 * that wait has no timeout (see [evaluateWithin]). Here the page's own timer gives up after
 * [timeoutMs], and the driver's wall clock [SCREENSHOT_PREP_DRIVER_MARGIN_MS] later gives up on a
 * page that cannot run timers either. Both throw, naming [what].
 */
internal fun awaitPaintedFrames(page: Page, what: String, timeoutMs: Int = VIDEO_PAINT_TIMEOUT_MS) {
    val painted = evaluateWithin(
        page,
        """(timeoutMs) => new Promise((resolve) => {
            const timer = setTimeout(() => resolve(false), timeoutMs);
            requestAnimationFrame(() => requestAnimationFrame(() => {
                clearTimeout(timer);
                resolve(true);
            }));
        })""",
        timeoutMs,
        timeoutMs + SCREENSHOT_PREP_DRIVER_MARGIN_MS,
        what
    )
    check(painted == true) { "$what: the page rendered no frame within $timeoutMs ms" }
}

/**
 * Has a relaunched docs-video target reached the point the movie may start?
 *
 * Either it is running past its launch phase, or the relaunch already ran to completion: its
 * generation moved past [stoppedGeneration] and it left no running state and no jobs. The second
 * case is a box that only *executes* — a `three { turntable(...) }` scene, say, whose motion lives
 * in the browser. Requiring a running state there could never be satisfied: the relaunch went
 * `launching` then finished, and every such capture timed out "waiting for relaunched video target
 * to reach its first active frame".
 */
internal fun relaunchedVideoTargetReady(
    stoppedGeneration: Int,
    runGeneration: Int,
    state: RunningState?,
    jobs: Int,
): Boolean {
    if (state != null) return state.watermark > stoppedGeneration && state.mode != "launching"
    return runGeneration > stoppedGeneration && jobs == 0
}

/**
 * Return a callback that starts (or simply admits) frame-synchronous capture.
 *
 * Docs captures prepare their clip against the already-running box, then restart the
 * same property only after the runloop capture hook is installed. The readiness
 * predicate keeps compilation/setup frames out of the movie and opens on the first
 * active frame of the relaunched value.
 */
private fun videoCapturePreparation(
    info: SessionInformation,
    page: Page,
    uid: String?,
    property: String,
    restartTarget: Boolean,
): suspend () -> FrameCaptureGate = {
    if (!restartTarget) {
        val ready: () -> Boolean = { true }
        FrameCaptureGate(
            ready = ready,
            resetAtFirstBoundary = {
                // Multi-box captures may deliberately keep an ambient driver alive. They still
                // need a clean presentation at movie frame zero; otherwise a warm-up card or
                // marker history becomes the first frame and varies with setup duration.
                uid?.let(info.boxes::get)?.let { target ->
                    target.markers.clear()
                }
                clearVideoPresentation(info, page, uid)
            }
        )
    } else {
        require(uid != null) { "restartTarget requires a box uid" }
        val target = info.boxes[uid]
            ?: throw IllegalArgumentException("No box '$uid' in ${info.documentName}")
        val code = target.getPropertyRaw(property) as? String
            ?: throw IllegalArgumentException("Box '$uid' has no string property '$property'")
        require(code.isNotBlank()) { "Box '$uid' property '$property' is empty" }

        target.ke.stop(target)
        // A stopped loop can still display once, on the tick it notices. Let that pass before the clear,
        // or the film opens on a picture from the preparation run.
        val stoppedAtTick = Runloop.runLoop.frame
        withTimeout(10_000) {
            while (Runloop.runLoop.frame < stoppedAtTick + 2) delay(1)
        }
        val oldOutput = withContext(playwrightDispatcher) {
            withTimeout(30_000) {
                while (!info.outputsDelivered()) delay(1)
            }
            outputMarkup(page, uid)
        }
        // The preparation run exists only to compile, size the editor/output surface and establish
        // the clip. A real restart must not inherit its marker histories or rendered editor output:
        // __m(...) markers deliberately outlive an ordinary relaunch, which otherwise makes a docs
        // movie begin with a machine-speed-dependent amount of pre-capture state.
        target.markers.clear()
        clearVideoPresentation(info, page, uid)
        val stoppedGeneration = target.runGeneration["default"] ?: -1
        target.ke.launchAll(
            target,
            Execute(
                uid = uid,
                type = property,
                line = 0,
                code = code,
                singleLine = false,
                property = property,
                strand = "default"
            ),
            code = code,
            strand = "default",
            reply = {}
        )

        val launchedAtEpoch = target.captureLaunchEpoch()
        val ready: () -> Boolean = {
            relaunchedVideoTargetReady(
                stoppedGeneration = stoppedGeneration,
                runGeneration = target.runGeneration["default"] ?: -1,
                state = target.currentRunningStates["default"],
                jobs = target.jobs.size,
            )
        }
        FrameCaptureGate(
            ready = ready,
            oldOutput = oldOutput,
            describe = {
                "epoch=${target.captureLaunchEpoch()} (launched at $launchedAtEpoch) " +
                    "stoppedGeneration=$stoppedGeneration runGeneration=${target.runGeneration} " +
                    "currentRunningStates=${target.currentRunningStates} jobs=${target.jobs.size}"
            },
            resetAtFirstBoundary = {
                // Stop/relaunch becomes observable to the browser asynchronously. Reset once more
                // at the exact first active runloop boundary: the old launch can no longer publish,
                // and the new launch has not yet accumulated a machine-speed-dependent history.
                target.markers.clear()
                clearVideoPresentation(info, page, uid, clearOutputContents = false)
            }
        )
    }
}

/**
 * Refuse to publish a recording that barely moves.
 *
 * "0 frames" was the only failure this encoder could report, so a recording could be perfectly
 * frame-accurate and still be worthless: the three `visualizers-inline-*` movies each held 36 frames
 * and exactly **3** distinct pictures, because capture is one image per runloop frame and the demo
 * they recorded only pushed a value every 12th frame. A near-static mp4 looks like a still until you
 * watch it, so nobody noticed for months.
 *
 * **The obvious metric is vacuous and was very nearly shipped here.** Counting distinct JPEG *bytes*
 * passes the broken recordings: those 36 near-identical frames were all byte-distinct, because
 * encoder noise differs frame to frame even when the picture does not. So this decodes each frame to
 * a coarse [SIGNATURE_WIDTH]-wide grey thumbnail and counts CONSECUTIVE pairs that differ
 * materially. The thumbnail is what makes it cheap and what makes it robust: it discards exactly the
 * high-frequency noise that made the byte comparison lie.
 */
internal fun assertVideoMoved(frames: List<ByteArray>, outputPath: Path) {
    if (frames.size < 4) return
    val signatures = frames.mapNotNull { coarseFrameSignature(it) }
    if (signatures.size < 4) return
    var moved = 0
    for (index in 1 until signatures.size) {
        val a = signatures[index - 1]
        val b = signatures[index]
        var delta = 0
        for (cell in a.indices) {
            if (kotlin.math.abs(a[cell] - b[cell]) > SIGNATURE_CELL_TOLERANCE) delta += 1
        }
        if (delta >= SIGNATURE_MOVED_CELLS) moved += 1
    }
    val floor = maxOf(2, ((signatures.size - 1) * MIN_VIDEO_MOVED_FRACTION).toInt())
    if (moved < floor) {
        throw IllegalStateException(
            "Video capture of ${outputPath.fileName} has ${frames.size} frame(s) but only $moved " +
                "consecutive pair(s) changed materially, floor is $floor. The recording is very nearly " +
                "a still. Either the recorded box updates far more slowly than the capture rate -- a " +
                "`visualizerFrame % N` throttle against one-image-per-runloop-frame capture is the " +
                "usual cause -- or nothing animated at all."
        )
    }
}

/**
 * Decode one JPEG frame to a small grey thumbnail, or null if it will not decode.
 *
 * Cells are BOX-AVERAGED rather than point-sampled. Nearest-neighbour subsampling of a 1680-wide
 * frame skips 12 of every 13 columns, which can step straight over a one-pixel trace line that is
 * the only thing moving; averaging cannot miss it.
 */
private fun coarseFrameSignature(jpeg: ByteArray): IntArray? = runCatching {
    val image = ImageIO.read(jpeg.inputStream()) ?: return@runCatching null
    if (image.width < 1 || image.height < 1) return@runCatching null
    val cols = minOf(SIGNATURE_WIDTH, image.width)
    val rows = maxOf(1, (cols.toLong() * image.height / image.width).toInt())
    val out = IntArray(cols * rows)
    for (row in 0 until rows) {
        val y0 = (row.toLong() * image.height / rows).toInt()
        val y1 = maxOf(y0 + 1, ((row + 1).toLong() * image.height / rows).toInt())
        for (col in 0 until cols) {
            val x0 = (col.toLong() * image.width / cols).toInt()
            val x1 = maxOf(x0 + 1, ((col + 1).toLong() * image.width / cols).toInt())
            var sum = 0L
            var count = 0
            for (y in y0 until minOf(y1, image.height)) {
                for (x in x0 until minOf(x1, image.width)) {
                    val rgb = image.getRGB(x, y)
                    val r = (rgb shr 16) and 0xff
                    val g = (rgb shr 8) and 0xff
                    val b = rgb and 0xff
                    sum += (r * 299 + g * 587 + b * 114) / 1000
                    count += 1
                }
            }
            out[row * cols + col] = if (count == 0) 0 else (sum / count).toInt()
        }
    }
    out
}.getOrNull()

/**
 * Encode an ordered list of JPEG frames to an H.264/MP4 file via ffmpeg.
 *
 * Frames are piped over stdin as concatenated JPEGs (image2pipe/mjpeg) and
 * normalized to a constant [fps] so playback duration is stable. Shared by the
 * fixed-duration poll recorder and the interactive [DocsUiRecorder].
 */
internal fun encodeJpegFramesToMp4(frames: List<ByteArray>, outputPath: Path, fps: Int, keepHeightFraction: Double? = null) {
    if (frames.isEmpty()) {
        throw IllegalStateException("Video capture sampled 0 frames")
    }
    assertVideoMoved(frames, outputPath)
    val safeFps = fps.coerceAtLeast(1)
    val ffmpeg = FFMPEG

    val filterParts = mutableListOf<String>()
    // One crop for every frame, so the movie has a single geometry: the top fraction of each
    // frame that the recorder measured as holding content (see recordFrameSynchronousToMp4).
    if (keepHeightFraction != null && keepHeightFraction < 1.0) {
        val f = String.format(Locale.US, "%.6f", keepHeightFraction.coerceIn(0.05, 1.0))
        filterParts.add("crop=iw:trunc(ih*$f/2)*2:0:0")
    }
    // Ensure dimensions are even (required by yuv420p)
    filterParts.add("pad=ceil(iw/2)*2:ceil(ih/2)*2")
    // Normalize to a constant output frame rate for stable playback duration.
    filterParts.add("fps=$safeFps")

    val args = buildList {
        addAll(listOf(ffmpeg, "-y"))
        // Input: concatenated JPEGs from stdin
        addAll(listOf("-f", "image2pipe", "-vcodec", "mjpeg", "-framerate", String.format("%.2f", safeFps.toDouble()), "-i", "-"))
        // Video filter
        addAll(listOf("-vf", filterParts.joinToString(",")))
        // Encoding
        addAll(listOf(
            "-c:v", "libx264",
            "-crf", "23",
            "-preset", "fast",
            "-pix_fmt", "yuv420p",
            "-movflags", "+faststart",
            "-an"
        ))
        add(outputPath.toString())
    }

    val process = ProcessBuilder(args)
        .redirectErrorStream(true)
        .start()
    process.outputStream.use { stdin ->
        for (frame in frames) {
            stdin.write(frame)
        }
    }
    val log = process.inputStream.bufferedReader().readText()
    val exitCode = process.waitFor()
    if (exitCode != 0) {
        throw IllegalStateException("ffmpeg encoding failed (exit=$exitCode):\n${args.joinToString(" ")}\n$log")
    }
    lprintln("info,video", "Encoded ${outputPath}: ${frames.size} source frames, output ${safeFps} fps")
}

/**
 * Compute the crop rect for a `drive` recording/still, reusing the same view-prep
 * (select box, open editor, pan, open outputs) as the screenshot commands so the
 * recorded region matches what a plain screenshot of the same [capture] mode would
 * produce. Runs on the Playwright thread.
 */
internal fun computeDriveClip(page: Page, capture: String, uid: String?, padding: Double): Rect? = when (capture) {
    "box" -> {
        val u = uid ?: error("capture=box requires a uid")
        requestBoxScreenshot(page, BoxScreenshotRequest(uid = u, padding = padding, openOutputs = true)).clip
    }
    "editor", "window-editor" -> requestWindowScreenshot(
        page,
        WindowScreenshotRequest(uid = uid, showEditor = true, editorOnly = capture == "editor", padding = padding)
    ).clip
    else -> requestWindowScreenshot(page, WindowScreenshotRequest(uid = uid, padding = padding)).clip
}

/**
 * Compute a crop rect (CSS px, + [padding]) from a CSS selector's bounding box — used to
 * clip a `drive` capture to an overlay that is not a box (command palette, popups, AI
 * panels). Returns null if the selector matches nothing or has zero size. Runs on the
 * Playwright thread.
 */
internal fun computeSelectorClip(page: Page, selector: String, padding: Double): Rect? {
    val raw = page.evaluate(
        """
        (sel) => {
          const el = document.querySelector(sel);
          if (!el) return null;
          const r = el.getBoundingClientRect();
          if (r.width <= 0 || r.height <= 0) return null;
          return { x: r.left, y: r.top, w: r.width, h: r.height };
        }
        """.trimIndent(),
        selector
    )
    val m = raw as? Map<*, *> ?: return null
    val x = (m["x"] as? Number)?.toDouble() ?: return null
    val y = (m["y"] as? Number)?.toDouble() ?: return null
    val w = (m["w"] as? Number)?.toDouble() ?: return null
    val h = (m["h"] as? Number)?.toDouble() ?: return null
    return Rect((x - padding).coerceAtLeast(0.0), (y - padding).coerceAtLeast(0.0), w + 2 * padding, h + 2 * padding)
}

/** Take a clipped PNG of the current page at [clip] (CSS px) and trim uniform borders. */
internal fun captureClippedScreenshot(page: Page, outputPath: Path, clip: Rect) {
    outputPath.parent?.let { Files.createDirectories(it) }
    val opts = Page.ScreenshotOptions().setPath(outputPath).setClip(Clip(clip.x, clip.y, clip.w, clip.h))
    page.screenshot(opts)
    restoreCaretBlinkAfterCapture(page)
    postProcessScreenshot(outputPath)
}

/**
 * Screenshot prep holds the editor's caret solid so a still never catches it mid-blink
 * (`holdCaretSolidForCapture` in the frontend); give the editor its own blinking back once the image is
 * taken. A page without the hook, or without an editor, is left alone.
 */
internal fun restoreCaretBlinkAfterCapture(page: Page) {
    runCatching { page.evaluate("() => window.afieldRestoreCaptureCursorBlinking && window.afieldRestoreCaptureCursorBlinking()") }
}

/**
 * Relaunch the target of a real-time capture and return as its new run begins. The gate of
 * [videoCapturePreparation] is too late for this: for a box that only starts a `go { }`, it opens once
 * that has finished.
 */
private suspend fun restartForRealTimeCapture(info: SessionInformation, page: Page, uid: String?, property: String) {
    val target = uid?.let(info.boxes::get)
    val oldGeneration = target?.runGeneration?.get("default") ?: -1
    val gate = videoCapturePreparation(info, page, uid, property, restartTarget = true)()
    fun begun() = target != null && (target.runGeneration["default"] ?: -1) > oldGeneration &&
        target.currentRunningStates["default"]?.mode != "launching"
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60)
    while (!begun() && !gate.ready()) {
        check(System.nanoTime() < deadline) {
            "Timed out waiting for relaunched video target to reach its first active frame ${gate.describe()}"
        }
        delay(5)
    }
    // The page was cleared before the relaunch. Clearing it again here would wait for the page to catch
    // up while the box runs on: under load that missed the whole of a two-second run.
}

/** One picture of a real-time recording, and the [System.nanoTime] it was asked for. */
internal class TimedFrame(val nanos: Long, val jpeg: ByteArray)

/**
 * [count] movie frames at [fps], each the picture taken nearest its moment, counted from [startNanos].
 *
 * A screenshot can take longer than a movie frame. Writing the pictures out one per movie frame then
 * plays them too fast: `rhythm.mp4`, recorded in real time, ran 1.5 times too fast that way. Here a
 * slow moment repeats a picture instead, and the film keeps the speed the page ran at.
 */
internal fun framesAtPlaybackRate(taken: List<TimedFrame>, startNanos: Long, fps: Int, count: Int): List<ByteArray> {
    if (taken.isEmpty()) return emptyList()
    var i = 0
    return (0 until count).map { k ->
        val at = startNanos + (k * 1_000_000_000.0 / fps).toLong()
        while (i + 1 < taken.size && kotlin.math.abs(taken[i + 1].nanos - at) <= kotlin.math.abs(taken[i].nanos - at)) i++
        taken[i].jpeg
    }
}

/**
 * Fixed-duration recorder: poll [page].screenshot() at up to [fps] for [durationSec] of real time
 * and encode it at the speed it ran ([framesAtPlaybackRate]). Used by the standalone window/box video
 * capture commands, which record ambient animation with no interleaved input.
 */
private fun recordScreencastToMp4(
    page: Page,
    outputPath: Path,
    clip: Rect?,
    durationSec: Double,
    fps: Int,
): ScreencastResult {
    val taken = mutableListOf<TimedFrame>()
    val safeFps = fps.coerceAtLeast(1)
    val targetFrames = videoFrameCount(durationSec, safeFps)
    val screenshotOptions = Page.ScreenshotOptions().setType(ScreenshotType.JPEG).setQuality(90)
    if (clip != null) {
        screenshotOptions.setClip(Clip(clip.x, clip.y, clip.w, clip.h))
    }

    val start = System.nanoTime()
    var next = 0
    while (next < targetFrames) {
        val due = start + (next * 1_000_000_000.0 / safeFps).toLong()
        val wait = due - System.nanoTime()
        if (wait > 0) Thread.sleep(wait / 1_000_000L, (wait % 1_000_000L).toInt())
        val at = System.nanoTime()
        taken += TimedFrame(at, page.screenshot(screenshotOptions))
        next = maxOf(next + 1, ((System.nanoTime() - start) * safeFps / 1_000_000_000.0).toInt())
    }

    lprintln("info,video", "Captured ${taken.size} pictures in ${durationSec}s for a movie of $targetFrames frames")
    encodeJpegFramesToMp4(framesAtPlaybackRate(taken, start, safeFps, targetFrames), outputPath, fps)
    return ScreencastResult(frameCount = targetFrames)
}

/**
 * Capture exactly one JPEG after each completed Field runloop frame.
 *
 * The runloop is deliberately blocked while Playwright waits for the browser to
 * paint and takes the screenshot. Capture speed therefore changes build time only:
 * the simulation cannot advance a second frame before the current one has entered
 * the ordered JPEG stream. [prepare] runs after the hook is live; docs use it to
 * relaunch the target and return a predicate that admits the first active frame.
 */
private suspend fun recordFrameSynchronousToMp4(
    info: SessionInformation,
    page: Page,
    outputPath: Path,
    clip: Rect?,
    durationSec: Double,
    fps: Int,
    visibleOutputUid: String? = null,
    trimEditorToContent: Boolean = false,
    prepare: suspend () -> FrameCaptureGate,
): ScreencastResult {
    val frames = mutableListOf<ByteArray>()
    // The lowest content edge any frame showed, in page CSS px (editor videos only).
    var contentBottom = 0.0
    val safeFps = fps.coerceAtLeast(1)
    val targetFrames = videoFrameCount(durationSec, safeFps)
    val installed = CompletableDeferred<Unit>()
    val completed = CompletableDeferred<Unit>()
    val gate = AtomicReference(FrameCaptureGate(ready = { false }))
    var resetAtFirstBoundary = false
    var gateHasOpened = false
    var visibleOutputSeen = visibleOutputUid == null
    var ticksHeld = 0
    val hookName = "docs-video-${UUID.randomUUID()}"
    val readyDeadline = AtomicReference(Long.MAX_VALUE)
    // A single sample at the deadline says what the state ended up as, not what it passed through --
    // and "never ran" and "ran, then stopped again" are the same final state. Keep the distinct
    // readings in order instead; the trace is what turns a readiness timeout into a diagnosis.
    val readinessTrace = mutableListOf<String>()
    val clockToken = AnimationClock.beginFrameIndexed(safeFps)

    val screenshotOptions = Page.ScreenshotOptions()
        .setType(ScreenshotType.JPEG)
        .setQuality(90)
        .setTimeout(PLAYWRIGHT_VIDEO_FRAME_TIMEOUT_MS)
    if (clip != null) {
        screenshotOptions.setClip(Clip(clip.x, clip.y, clip.w, clip.h))
    }
    withContext(playwrightDispatcher) {
        page.evaluate(
            """() => {
                let style = document.getElementById('field-frame-sync-stability');
                if (!style) {
                    style = document.createElement('style');
                    style.id = 'field-frame-sync-stability';
                    style.textContent =
                        '*, *::before, *::after { animation: none !important; transition: none !important; }' +
                        '.field-webgl-background { display: none !important; }' +
                        '.monaco-editor .cursor { visibility: hidden !important; }' +
                        '.monaco-editor textarea { caret-color: transparent !important; }';
                    document.head.appendChild(style);
                }
                window.fieldMovieStart = window.fieldMovieMs = performance.now();
            }""".trimIndent()
        )
    }

    Runloop.runLoop.postRun.setUnowned(hookName, sequence {
        installed.complete(Unit)
        while (frames.size < targetFrames && !completed.isCompleted) {
            val currentGate = gate.get()
            // The gate answers "has the relaunched value reached its first active frame?" — a *start*
            // condition. Re-asking it every frame quietly turned it into a requirement that the target
            // stay running for the whole clip, and a docs movie is entitled to outlive its animation:
            // `running_and_stopping.mp4` exists precisely to show four and a half seconds of motion and
            // then three and a half of frozen red. Its animation calls `end()` at frame 91 of 160, the
            // gate shut, and the recorder reported the long-expired *readiness* deadline — "timed out
            // waiting for the relaunched video target to reach its first active frame" about a target
            // that had reached it 91 frames earlier. Latch it: readiness is decided once.
            //
            // A target that dies early therefore yields a clip that freezes early rather than an error.
            // That is the right split: `assertVideoMoved` already refuses to publish a recording
            // that barely moves, and it can tell a frozen tail from a frozen movie. This gate cannot.
            if (gateHasOpened || currentGate.ready()) {
                gateHasOpened = true
                try {
                    if (!resetAtFirstBoundary) {
                        runBlocking { currentGate.resetAtFirstBoundary() }
                        resetAtFirstBoundary = true
                        yield(Unit)
                        continue
                    }
                    // The target's first pass comes a tick or two after it counts as running. Hold the
                    // movie and its clock until there is something to see, or every film opens, and
                    // shows as its poster, an empty panel.
                    if (visibleOutputUid != null && frames.isEmpty() && ticksHeld < MAX_TICKS_BEFORE_FIRST_OUTPUT) {
                        ticksHeld++
                        if (!runBlocking(playwrightDispatcher) { firstOutputShown(info, page, visibleOutputUid, currentGate.oldOutput) }) {
                            yield(Unit)
                            continue
                        }
                    }
                    val frame = runBlocking(playwrightDispatcher) {
                        // `send(set-output)` is asynchronous. Without this barrier, frame N can
                        // contain output N in one run and output N-1 in another even though the
                        // simulation itself is identical. The browser ACK is scheduled only after
                        // its output handler has mutated the DOM; awaitPaintedFrames below then
                        // guarantees a paint of that acknowledged state.
                        withTimeout(10_000) {
                            while (!info.outputsDelivered()) delay(1)
                        }
                        if (visibleOutputUid != null && visibleVideoOutputReady(page, visibleOutputUid)) {
                            visibleOutputSeen = true
                        }
                        // The 3D viewer turns and follows by this clock while it is set.
                        page.evaluate("ms => { window.fieldMovieMs = window.fieldMovieStart + ms }", frames.size * 1000.0 / safeFps)
                        // Let websocket output and layout reach a painted browser frame while
                        // Field itself remains parked at this exact runloop boundary.
                        awaitPaintedFrames(page, "docs video: painting frame ${frames.size + 1} of $targetFrames")
                        if (trimEditorToContent) {
                            editorContentBottom(page)?.let { if (it > contentBottom) contentBottom = it }
                        }
                        page.screenshot(screenshotOptions)
                    }
                    frames += frame
                    AnimationClock.advance(clockToken)
                } catch (t: Throwable) {
                    completed.completeExceptionally(t)
                    break
                }
            } else {
                currentGate.describe().takeIf { it.isNotBlank() && it != readinessTrace.lastOrNull() }
                    ?.let { if (readinessTrace.size < 24) readinessTrace += it }
                if (System.nanoTime() > readyDeadline.get()) {
                    completed.completeExceptionally(
                        IllegalStateException(
                            "Timed out waiting for relaunched video target to reach its first active frame" +
                                readinessTrace.joinToString("") { "\n    $it" }
                        )
                    )
                    break
                }
            }
            yield(Unit)
        }
        if (!completed.isCompleted) {
            if (!visibleOutputSeen) {
                completed.completeExceptionally(
                    IllegalStateException(
                        "Frame-synchronous capture completed without visible output from box $visibleOutputUid"
                    )
                )
            } else {
                completed.complete(Unit)
            }
        }
    })

    try {
        installed.await()
        gate.set(prepare())
        readyDeadline.set(System.nanoTime() + TimeUnit.SECONDS.toNanos(60))
        completed.await()
    } finally {
        Runloop.runLoop.postRun.remove(hookName)
        AnimationClock.endFrameIndexed(clockToken)
        withContext(NonCancellable + playwrightDispatcher) { runCatching { page.evaluate("() => { window.fieldMovieMs = null }") } }
    }

    lprintln("info,video", "Captured ${frames.size} frame-synchronous frames")
    // Editor movies are shot against the whole editor pane, so their raster does not depend on when
    // inline view-zones arrived. Most of that pane is empty below the code. Each frame measured the
    // pane's content edge (text, view-zones and inline output, from Monaco's own layout); the movie
    // is cut once, at the lowest edge any frame reached, so the crop still does not depend on timing
    // within the recording and nothing any frame showed is lost.
    val keepFraction = if (trimEditorToContent && clip != null && contentBottom > 0.0) {
        ((contentBottom + EDITOR_VIDEO_BOTTOM_PAD - clip.y) / clip.h).coerceIn(0.05, 1.0)
    } else null
    keepFraction?.let { lprintln("info,video", "Trimming editor video to ${"%.3f".format(it)} of the pane height") }
    withContext(Dispatchers.IO) {
        encodeJpegFramesToMp4(frames, outputPath, safeFps, keepFraction)
    }
    return ScreencastResult(frameCount = frames.size)
}

private const val EDITOR_VIDEO_BOTTOM_PAD = 24.0

/** How many runloop ticks a movie waits for its target's first output before filming without it. */
private const val MAX_TICKS_BEFORE_FIRST_OUTPUT = 10

/** The markup of box [uid]'s output area, for telling one run's output from the next. */
private fun outputMarkup(page: Page, uid: String): String = page.evaluate(
    """uid => {
        const box = Array.from(document.getElementsByClassName('box')).find(candidate => candidate.uid === uid);
        return Array.from(box ? box.querySelectorAll('.outputArea .disclosure-content') : []).map(e => e.innerHTML).join('');
    }""".trimIndent(),
    uid
) as String

/**
 * True once box [uid] shows output other than [oldOutput], which the page can put back after a clear.
 * A box that draws the same thing every run is filmed when the ticks run out. A 3D panel counts when its scene has arrived, not while it says
 * "waiting for data": the page gets a moment to load it here, and the server answers it between ticks.
 */
private suspend fun firstOutputShown(info: SessionInformation, page: Page, uid: String, oldOutput: String?): Boolean {
    withTimeout(10_000) {
        while (!info.outputsDelivered()) delay(1)
    }
    if (!visibleVideoOutputReady(page, uid)) return false
    if (oldOutput != null && outputMarkup(page, uid) == oldOutput) return false
    val waiting = page.evaluate(
        """async uid => {
            const box = Array.from(document.getElementsByClassName('box')).find(candidate => candidate.uid === uid);
            const waiting = () => Array.from(box ? box.querySelectorAll('.outputArea iframe') : []).some(frame => {
                try {
                    if (new URL(frame.src, location.href).pathname !== '/threejs') return false;
                    const meta = frame.contentDocument && frame.contentDocument.getElementById('meta');
                    return !meta || meta.textContent.startsWith('waiting for data');
                } catch (e) { return false; }
            });
            const deadline = performance.now() + 250;
            while (waiting() && performance.now() < deadline) await new Promise(resolve => setTimeout(resolve, 20));
            return waiting();
        }""".trimIndent(),
        uid
    )
    return waiting != true
}

/**
 * The bottom of what the visible Monaco editor is showing, in page CSS px: the larger of its
 * content height (lines plus view-zones, from Monaco's layout) and the lowest rendered line,
 * view-zone or inline output. The same reading `clipForRenderedEditorContent` (Main.kt) trims a
 * still editor capture with.
 */
private fun editorContentBottom(page: Page): Double? = (page.evaluate(
    """
    () => {
      const container = document.querySelector('.monaco-editor-container');
      if (!container) return null;
      const rect = container.getBoundingClientRect();
      const editor = window.globalEditor;
      let contentHeight = 0;
      try { contentHeight = Number(editor && editor.getContentHeight && editor.getContentHeight()) || 0; } catch (e) {}
      let header = 0;
      const hover = container.querySelector('.hoverlay');
      if (hover) header = hover.getBoundingClientRect().height;
      let domBottom = 0;
      for (const el of container.querySelectorAll('.view-lines > div, .view-zones > div, .margin-view-zones > div, .execution_output')) {
        const r = el.getBoundingClientRect();
        if (r.width <= 0 || r.height <= 0) continue;
        domBottom = Math.max(domBottom, r.bottom - rect.top);
      }
      const bottom = Math.min(rect.height, Math.max(domBottom, header + contentHeight));
      return rect.top + window.scrollY + bottom;
    }
    """.trimIndent()
) as? Number)?.toDouble()

/**
 * Interactive recorder. Unlike [recordScreencastToMp4] this exposes explicit
 * start/stop so a scripted sequence of UI actions can run *while* recording.
 *
 * The frame-grab loop runs as a coroutine on [playwrightScope] (the single
 * "afield-playwright" thread). It grabs a JPEG frame then `delay`s/`yield`s to
 * the next frame boundary — and because delay/yield free the dispatcher thread,
 * driver actions marshaled onto the same dispatcher (see [DocsUiDriver]) run in
 * the gaps between frames. So the recorded clip shows the keypresses/clicks as
 * they happen, on one thread, deterministically — no CDP screencast required.
 */
class DocsUiRecorder(
    private val page: Page,
    private val clip: Rect?,
    private val fps: Int,
    /**
     * When set, frames are grabbed unclipped and every frame is cropped, at [stopAndEncode], to the
     * rectangle this returns then. For a drive whose subject grows while it runs (a box whose
     * script opens a new output panel), a clip measured at the start would cut the result off.
     * Runs on the Playwright dispatcher.
     */
    private val clipAtEnd: (() -> Rect?)? = null,
) {
    private val frames = java.util.concurrent.ConcurrentLinkedQueue<TimedFrame>()
    @Volatile private var running = false
    private var job: Job? = null

    fun start() {
        if (running) return
        running = true
        val safeFps = fps.coerceAtLeast(1)
        val frameIntervalMs = (1000.0 / safeFps.toDouble()).toLong().coerceAtLeast(1L)
        val options = Page.ScreenshotOptions().setType(ScreenshotType.JPEG).setQuality(90)
        if (clip != null && clipAtEnd == null) {
            options.setClip(Clip(clip.x, clip.y, clip.w, clip.h))
        }
        job = playwrightScope.launch {
            while (running) {
                val t0 = System.nanoTime()
                runCatching { frames.add(TimedFrame(t0, page.screenshot(options))) }
                    .onFailure { lprintln("warning,video", "frame grab failed: ${it.message}") }
                val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                val sleepMs = frameIntervalMs - elapsedMs
                if (sleepMs > 0) delay(sleepMs) else yield()
            }
        }
    }

    @Volatile private var scriptStartNanos: Long? = null

    /**
     * The drive script has begun to run. Recording starts before the fragment is compiled, so
     * everything before this is the page sitting still while Kotlin compiles (2–4 s for the
     * survival-guide intro); [stopAndEncode] keeps only half a second of it as a lead-in.
     */
    fun markScriptStart() {
        if (scriptStartNanos == null) scriptStartNanos = System.nanoTime()
    }

    /**
     * Stop the loop, encode the collected frames to [outputPath] at the speed the page ran
     * ([framesAtPlaybackRate]), return the movie's frame count.
     */
    suspend fun stopAndEncode(outputPath: Path): Int {
        running = false
        job?.join()
        val stopped = System.nanoTime()
        val all = frames.toList()
        val first = all.firstOrNull()?.nanos ?: stopped
        val from = maxOf(first, (scriptStartNanos ?: first) - 500_000_000L)
        val kept = all.dropWhile { it.nanos < from }
        val pictures = kept.map { it.jpeg }
        val cropped = clipAtEnd?.let { measure -> cropFramesTo(pictures, measure) } ?: pictures
        val safeFps = fps.coerceAtLeast(1)
        val count = if (kept.isEmpty()) 0 else videoFrameCount((stopped - from) / 1e9, safeFps)
        val captured = framesAtPlaybackRate(kept.zip(cropped) { frame, jpeg -> TimedFrame(frame.nanos, jpeg) }, from, safeFps, count)
        outputPath.parent?.let { Files.createDirectories(it) }
        encodeJpegFramesToMp4(captured, outputPath, fps)
        return captured.size
    }

    val frameCount: Int get() = frames.size

    /** Crops unclipped frames to the CSS-px rectangle [measure] returns now, scaled by the page's pixel ratio. */
    private suspend fun cropFramesTo(source: List<ByteArray>, measure: () -> Rect?): List<ByteArray> {
        if (source.isEmpty()) return source
        val (rect, ratio) = withContext(playwrightDispatcher) {
            measure() to ((page.evaluate("() => window.devicePixelRatio") as? Number)?.toDouble() ?: 1.0)
        }
        rect ?: return source
        return source.map { bytes ->
            val image = ImageIO.read(java.io.ByteArrayInputStream(bytes)) ?: return@map bytes
            val x = (rect.x * ratio).toInt().coerceIn(0, image.width - 2)
            val y = (rect.y * ratio).toInt().coerceIn(0, image.height - 2)
            // Even sides, as the yuv420 encode needs.
            val w = ((rect.w * ratio).toInt().coerceAtMost(image.width - x) / 2 * 2).coerceAtLeast(2)
            val h = ((rect.h * ratio).toInt().coerceAtMost(image.height - y) / 2 * 2).coerceAtLeast(2)
            val cropped = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB)
            cropped.createGraphics().apply { drawImage(image.getSubimage(x, y, w, h), 0, 0, null); dispose() }
            java.io.ByteArrayOutputStream().also { ImageIO.write(cropped, "jpg", it) }.toByteArray()
        }
    }

    /** True once the drive's script has filmed its own video ([DocsUiDriver.filmCanvasFlight]): nothing to encode. */
    @Volatile
    var discarded: Boolean = false
        private set

    /** Stop the loop and drop its frames: the drive's video is being written another way. */
    suspend fun discard() {
        discarded = true
        running = false
        job?.join()
        frames.clear()
    }
}

/**
 * The single object a `drive` script touches. Every method marshals onto the
 * Playwright dispatcher and blocks the calling (main runloop) thread for the
 * result, so scripts never touch the thread-bound [Page] directly. `wait` sleeps
 * on the *calling* thread, leaving the Playwright thread free to keep grabbing
 * recorder frames.
 */
class DocsUiDriver internal constructor(
    private val pageProvider: () -> Page,
) {
    /** Set by the drive op when it records; [scriptStarted] tells it the script is running. */
    internal var recorder: DocsUiRecorder? = null

    /** The document the drive runs in; set by the drive op. */
    internal var session: SessionInformation? = null

    /** Called by the drive op's prelude, the script's first statement. */
    fun scriptStarted() { recorder?.markScriptStart() }

    /**
     * Films a canvas flight through [stops] to [path] (the drive's video, `vid` in the script) with the
     * recorder box code's `canvasFlight(record = ...)` uses, frame by frame, instead of recording the
     * drive in real time. [width] and [height] null keep the window's size; the call returns once
     * the film is written, and fails if the film came out short or missed a stop.
     */
    fun filmCanvasFlight(
        path: String,
        stops: List<String>,
        legSeconds: Double = 6.0,
        holdSeconds: Double = 2.0,
        orbitDegreesPerSecond: Double = 8.0,
        fps: Int = 30,
        width: Int? = null,
        height: Int? = null,
        pixelRatio: Double = 2.0
    ): afield.app.protocol.AgentCanvasFlightResponse {
        val info = session ?: error("filmCanvasFlight: this driver has no document")
        recorder?.let { runBlocking { it.discard() } }
        val request = afield.app.protocol.AgentCanvasFlight(
            afield.app.canvas.CanvasFlightSpec(stops.map { afield.app.canvas.CanvasFlightStop(it) }, legSeconds, holdSeconds, orbitDegreesPerSecond),
            path, fps, width, height, pixelRatio
        )
        val film = playwrightScope.async { recordCanvasFlight(info, request) }
        // Keep the runloop turning while the film is made, as [pause] does.
        while (!film.isCompleted) idle(20L)
        val reply = runBlocking { film.await() }
        check(reply.ok) { "filmCanvasFlight: ${reply.message}" }
        lprintln("info,docs", "drive filmed a canvas flight: ${reply.frameCount} frames -> $path")
        return reply
    }

    /**
     * Films the timeline file at [timeline] (`film-page --timeline`, [FilmTimeline]) of this driver's document to
     * [path] (the drive's video, `vid` in the script), frame by frame, instead of recording the drive in real time.
     * The timeline's duration, rate and size apply unless given here; box names in it are this document's.
     */
    fun filmTimeline(
        path: String,
        timeline: String,
        durationSec: Double? = null,
        fps: Int? = null,
        width: Int? = null,
        height: Int? = null,
        pixelRatio: Double? = null,
    ): afield.app.protocol.AgentPageFilmResponse {
        val info = session ?: error("filmTimeline: this driver has no document")
        recorder?.let { runBlocking { it.discard() } }
        val file = java.io.File(timeline).let { if (it.isAbsolute) it else java.io.File(System.getProperty("user.dir"), timeline) }
        val request = afield.app.protocol.AgentPageFilm(
            url = "@session", path = path, durationSec = durationSec ?: 0.0, fps = fps ?: 0, width = width ?: 0, height = height ?: 0,
            pixelRatio = pixelRatio ?: 0.0, timeline = file.readText(), loadTimeoutMs = 120_000,
        )
        val film = playwrightScope.async { filmPage(request, info) }
        // Keep the runloop turning while the film is made, as [pause] does.
        while (!film.isCompleted) idle(20L)
        val reply = runBlocking { film.await() }
        check(reply.ok) { "filmTimeline: ${reply.message}" }
        lprintln("info,docs", "drive filmed a timeline: ${reply.frameCount} frames -> $path")
        return reply
    }

    private fun run(request: AgentPlaywrightInputRequest): JsonElement? =
        runBlocking(playwrightDispatcher) {
            performWindowAction(pageProvider(), request).first
        }

    fun press(key: String) { run(AgentPlaywrightInputRequest(action = "keyPress", key = key)) }
    fun key(key: String) = press(key)
    fun down(key: String) { run(AgentPlaywrightInputRequest(action = "keyDown", key = key)) }
    fun up(key: String) { run(AgentPlaywrightInputRequest(action = "keyUp", key = key)) }
    fun type(text: String) { run(AgentPlaywrightInputRequest(action = "typeText", script = text)) }
    fun click(uid: String) { run(AgentPlaywrightInputRequest(action = "clickBox", uid = uid)) }
    fun clickSelector(selector: String) { run(AgentPlaywrightInputRequest(action = "clickSelector", selector = selector)) }
    fun hover(uid: String) { run(AgentPlaywrightInputRequest(action = "hover", uid = uid)) }
    fun hoverSelector(selector: String) { run(AgentPlaywrightInputRequest(action = "hover", selector = selector)) }
    fun drag(uid: String, dx: Double, dy: Double, steps: Int = 12, hold: Boolean = false) {
        run(AgentPlaywrightInputRequest(action = "dragBox", uid = uid, dx = dx, dy = dy, steps = steps, hold = hold))
    }
    /** Release [button] (left, middle or right), including a drag captured beyond the window. */
    fun mouseUp(button: String = "left") {
        runBlocking(playwrightDispatcher) {
            pageProvider().mouse().up(com.microsoft.playwright.Mouse.UpOptions()
                .setButton(com.microsoft.playwright.options.MouseButton.valueOf(button.uppercase())))
        }
    }

    /** Press [button] (left, middle or right) at the current position; pair with [moveMouse] and [mouseUp] for a drag. */
    fun mouseDown(button: String = "left") {
        runBlocking(playwrightDispatcher) {
            pageProvider().mouse().down(com.microsoft.playwright.Mouse.DownOptions()
                .setButton(com.microsoft.playwright.options.MouseButton.valueOf(button.uppercase())))
        }
    }

    /** Move the real mouse to ([x], [y]) in CSS px, in [steps] steps, as a hand would (canvas hover state, `n`'s drop point). */
    fun moveMouse(x: Double, y: Double, steps: Int = 1) {
        runBlocking(playwrightDispatcher) {
            pageProvider().mouse().move(x, y, com.microsoft.playwright.Mouse.MoveOptions().setSteps(steps.coerceAtLeast(1)))
        }
    }

    /** Click the real mouse at ([x], [y]) in CSS px, with the [modifiers] (`"Alt"`, `"Shift"`, ...) held. */
    fun clickAt(x: Double, y: Double, vararg modifiers: String) {
        runBlocking(playwrightDispatcher) {
            val page = pageProvider()
            modifiers.forEach { page.keyboard().down(it) }
            try {
                page.mouse().click(x, y)
            } finally {
                modifiers.reversed().forEach { page.keyboard().up(it) }
            }
        }
    }

    /** Double-click the real mouse at ([x], [y]) in CSS px: adding a key in the keyframe editor, say. */
    fun doubleClickAt(x: Double, y: Double) {
        runBlocking(playwrightDispatcher) { pageProvider().mouse().dblclick(x, y) }
    }

    /**
     * Scroll the real wheel by ([dx], [dy]) at ([x], [y]) in CSS px, with the [modifiers] held:
     * `"Control"` for a pinch-style zoom, say.
     */
    fun wheel(x: Double, y: Double, dx: Double, dy: Double, vararg modifiers: String) {
        runBlocking(playwrightDispatcher) {
            val page = pageProvider()
            page.mouse().move(x, y)
            modifiers.forEach { page.keyboard().down(it) }
            try {
                page.mouse().wheel(dx, dy)
            } finally {
                modifiers.reversed().forEach { page.keyboard().up(it) }
            }
        }
    }

    /** Right-click the real mouse at ([x], [y]) in CSS px, to open a context menu. */
    fun rightClickAt(x: Double, y: Double) {
        runBlocking(playwrightDispatcher) {
            pageProvider().mouse().click(
                x, y,
                com.microsoft.playwright.Mouse.ClickOptions().setButton(com.microsoft.playwright.options.MouseButton.RIGHT)
            )
        }
    }

    /**
     * Type [text] one key at a time, [delayMs] apart, so a recording shows the typing. Each key is
     * its own trip to the Playwright thread and the wait between keys is [pause], so the recorder
     * (on that same thread) keeps grabbing frames and the runloop keeps turning; one long
     * `keyboard.type(text, delay)` would hold the Playwright thread and freeze the video.
     */
    fun typeSlowly(text: String, delayMs: Long = 70L) {
        for (ch in text) {
            if (ch == '\n') press("Enter") else run(AgentPlaywrightInputRequest(action = "typeText", script = ch.toString()))
            idle(delayMs)
        }
    }

    fun eval(script: String): JsonElement? =
        run(AgentPlaywrightInputRequest(action = "pageEval", script = script, scriptMode = "body"))

    /**
     * True once [keypressDisplay] has switched the display on; the drive op switches it off again
     * after the script, because the capture page outlives one fence and the next capture would
     * otherwise show its keys too.
     */
    var keypressDisplayTouched: Boolean = false
        private set

    /**
     * Switch Field's keypress display (the palette's Toggle Keypress Display, `keycast.js`) [on] or
     * off, without its toast, so a recording shows each key and click as a caption over the canvas.
     */
    fun keypressDisplay(on: Boolean = true) {
        val result = eval(
            "const k = window.fieldKeycast; if (!k) return 'missing';" +
                (if (on) "k.enable({ quiet: true });" else "k.disable({ quiet: true });") +
                "return k.isEnabled() ? 'on' : 'off';"
        ).let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
        check(result == (if (on) "on" else "off")) { "keypressDisplay($on): the keypress display answered $result" }
        if (on) keypressDisplayTouched = true
    }

    /**
     * Make the editor pane [px] CSS pixels tall, as dragging its edge would, and lay the editor out
     * again. Screenshot prep sizes the pane for a window capture (840–1200 px), and the note beside the
     * cursor sits at the pane's foot, so a short program's figure is mostly empty pane between the code
     * and its note; a pane sized to the figure keeps them together. It lasts until the next screenshot
     * prep re-sizes the pane, so take the still inside the script — a `clip-selector` fence's
     * `ui.shotClip` does — rather than with the op's own capture, which re-preps.
     */
    fun editorHeight(px: Int) {
        eval(
            "var c = document.querySelector('.monaco-editor-container');" +
                "if (!c) return false; c.style.height = '${px}px';" +
                "if (window.globalEditor && window.globalEditor.layout) window.globalEditor.layout();" +
                "return true;"
        )
        idle(400L)
    }

    /** Open (and pan to) a box's code editor, reusing the screenshot editor-prep path. */
    fun openEditor(uid: String, property: String = "code") {
        awaitBoxOnPage(pageProvider, uid, ::idle); val response = runBlocking(playwrightDispatcher) {
            requestWindowScreenshot(
                pageProvider(),
                WindowScreenshotRequest(uid = uid, property = property, showEditor = true, panIntoView = true)
            )
        }
        check(response.success) { "openEditor($uid, $property): ${response.message}" }
    }

    /** Screenshot the whole page to [path] *now* (script-timed — use for transient states). */
    fun shot(path: String) {
        runBlocking(playwrightDispatcher) {
            val p = java.nio.file.Path.of(path)
            p.parent?.let { Files.createDirectories(it) }
            pageProvider().screenshot(Page.ScreenshotOptions().setPath(p))
            restoreCaretBlinkAfterCapture(pageProvider())
            postProcessScreenshot(p)
        }
    }

    /**
     * Selectors a [shotClip] could not find, in call order. The `drive` op reads this after the
     * script and fails the capture, because a thrown error inside a drive fragment does not by
     * itself stop the REPL from running the next statement.
     */
    val clipFailures: MutableList<String> = mutableListOf()

    /**
     * Screenshot, clipped to a CSS selector's bounds, to [path] *now*. Use for overlays that
     * close on blur (command palette, popups, AI panels) — capture while still open.
     *
     * If the selector matches nothing visible, no file is written and this throws. It used to
     * fall back to a full-page shot, which is how `funFeatures.md`'s layers figure shipped as a
     * 4400x5600 picture of the whole window with no palette in it.
     */
    fun shotClip(path: String, selector: String, padding: Double = 8.0) {
        val clip = runBlocking(playwrightDispatcher) {
            val page = pageProvider()
            computeSelectorClip(page, selector, padding)?.also { clip ->
                captureClippedScreenshot(page, java.nio.file.Path.of(path), clip)
            }
        }
        if (clip == null) {
            clipFailures += selector
            error("shotClip: selector '$selector' matched nothing visible; no screenshot written to $path")
        }
    }

    /**
     * Block until [selector] is visible (or [timeoutMs] elapses), so a capture waits for an
     * async panel to populate instead of guessing a fixed pause. E.g. wait for
     * `text=Creates a mutable` after Control+Space so the autocomplete docs have rendered.
     * Swallows the timeout — the caller captures whatever state exists.
     *
     * Polls (rather than one blocking `waitFor`) and pumps the runloop between polls via [idle],
     * so content that only appears once a main-runloop RPC resolves — the autocomplete popup and
     * its docs arrive from the `complete` handler on the main runloop — is not deadlocked by a
     * blocking wait on that same thread.
     */
    fun waitForSelector(selector: String, timeoutMs: Double = 15000.0) {
        val deadline = System.currentTimeMillis() + timeoutMs.toLong()
        while (System.currentTimeMillis() < deadline) {
            val visible = runCatching {
                runBlocking(playwrightDispatcher) {
                    pageProvider().locator(selector).first().isVisible()
                }
            }.getOrDefault(false)
            if (visible) return
            idle(120L)
        }
    }

    // Named `pause` rather than `wait` because `fun wait(Long)` would collide with
    // java.lang.Object.wait(long).
    fun pause(ms: Long) { idle(ms) }
    fun pause(ms: Int) = pause(ms.toLong())
    fun pause(ms: Double) = pause(ms.toLong())

    /**
     * Wait [ms] without freezing the main runloop. The drive fragment runs *on* the main runloop
     * thread (inside `Framer.frame()`), so a bare `Thread.sleep` would stall the loop and starve
     * everything queued on it — most importantly the `complete`/`resolve-completion` RPCs behind a
     * live Ctrl+Space. Pumping the runloop instead reproduces an idle loop: the state a real user
     * leaves the editor in after triggering autocomplete, which is when the popup populates. This
     * re-enters `frame()`, so any *heavy* main-runloop compile (the K1 completion bootstrap) must
     * already be done before we get here — the drive op warms it up front for exactly this reason.
     * Off the main thread (e.g. a recording-only drive) a plain sleep is correct and lets the
     * off-thread recorder keep grabbing frames.
     */
    private fun idle(ms: Long) {
        if (ms <= 0) return
        if (Runloop.isMainThread) {
            val deadline = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < deadline) {
                Runloop.runLoop.main.frame()
                Thread.sleep(2L)
            }
        } else {
            Thread.sleep(ms)
        }
    }
}

/**
 * Wait, pumping the Runloop through [pump], until the page shows box [uid].
 *
 * A drive fragment runs *on* the Runloop, and a box it has just made (often its own,
 * `__docs_drive__`) reaches the page only when the Runloop flushes. [DocsUiDriver.openEditor]
 * used to ask the page for the box at once, without yielding, so the page could poll for the
 * whole preparation window for a box whose creation was queued behind the very drive that
 * wanted it (completion_ranking's popup-decides-fline-dot, 2026-10-27). Gives up after
 * [timeoutMs] and lets the caller report the box as missing.
 */
private fun awaitBoxOnPage(page: () -> Page, uid: String, pump: (Long) -> Unit, timeoutMs: Long = 15_000L) {
    val script = "uid => Array.from(document.getElementsByClassName('box'))" +
        ".some(e => (e.uid || e.getAttribute('uid') || e.getAttribute('data-uid')) === uid)"
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
        val present = runCatching {
            runBlocking(playwrightDispatcher) { page().evaluate(script, uid) == true }
        }.getOrDefault(false)
        if (present) return
        pump(120L)
    }
}

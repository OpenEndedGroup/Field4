package afield.media.browser

import java.io.File
import java.io.PrintWriter
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * A Chromium tab with the full browser control plane and no picture, for driving or scraping a page
 * from a box without a renderer.
 *
 * [HeadlessPuppetBrowser] uses the same Electron producer and protocol as [FieldUiBrowserTexture],
 * started with frames dropped at the source. `HeadlessPuppetBrowserTest` exercises it.
 */

/**
 * A Chromium tab with no picture: the whole [PuppetBrowserControl] plane — navigation, pointer,
 * keyboard, IME, touch, promise-aware JavaScript, the isolated world, arbitrary CDP and the
 * allowlisted page→Field request bridge — with no [afield.graphics.vulkan.Renderer], no Vulkan surface, no
 * native handle bridge and no readback socket.
 *
 * The same Electron producer and the same wire protocol as [FieldUiBrowserTexture]; the only
 * difference is that it is started in the producer's no-frames mode, so its paints are dropped at
 * the source. That matters beyond saving a GPU: it is what lets the browser stack be *tested*, and
 * what lets a box treat a page as a data source rather than as a texture. See
 * [text], [attribute], [table] and [waitFor] in PuppetBrowserPage.kt for that second use.
 *
 * The tab is still a real, laid-out, script-running page: offscreen rendering stays on at
 * [framesPerSecond], which keeps `requestAnimationFrame`, timers and layout behaving as they do on
 * the texture path, and the frames are thrown away at the producer.
 *
 * Close it. It owns an operating-system process.
 */
class HeadlessPuppetBrowser(
    /** Loaded as the producer starts; [loaded] completes when it has finished. */
    val url: String = "about:blank",
    width: Int = 1280,
    height: Int = 720,
    deviceScaleFactor: Double = 1.0,
    /**
     * Offscreen frames per second. Nothing consumes them, but Chromium only acknowledges a
     * dispatched `mouseMoved` on the renderer's next frame, so this is the pointer's latency floor:
     * at 1 a mouse move costs a second. Raise it if you are driving a page, drop it to 1 if you are
     * only reading one.
     */
    val framesPerSecond: Int = 8,
    projectRoot: File = locateFieldProjectRoot(),
) : ElectronBrowserControl(url) {
    private val closed = AtomicBoolean(false)
    private val writer = AtomicReference<PrintWriter?>()
    private val firstLoad = CompletableFuture<PuppetBrowserState>()

    /** Viewport size in CSS pixels. Nothing samples it; scripts and media queries still see it. */
    val viewport = ExternalBrowserSurfaceSpec(
        width = width,
        height = height,
        deviceScaleFactor = deviceScaleFactor,
    )

    internal override val session = ElectronBrowserTextureSession(
        projectRoot = projectRoot,
        surface = null,
        url = url,
        spec = viewport,
        writer = writer,
        loadedAfterFrame = AtomicLong(Long.MAX_VALUE),
        readyBoxUid = null,
        transport = null,
        stateListener = ::updateState,
        eventListener = ::dispatchEvent,
        pageRequest = ::handlePageRequest,
        loadedListener = { state -> firstLoad.complete(state) },
        framesPerSecond = framesPerSecond,
    )

    /**
     * Completes when the tab first reaches `did-finish-load`. [navigate] is the barrier for every
     * later page; this one exists because the constructor's [url] is loaded before you can call
     * anything.
     */
    val loaded: CompletableFuture<PuppetBrowserState> get() = firstLoad

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        firstLoad.completeExceptionally(PuppetBrowserCommandException("Puppet browser closed before it loaded"))
        session.close()
    }

    companion object {
        /**
         * Why a headless browser cannot start here, or null if one can.
         *
         * Only for callers that must degrade rather than fail — a test that skips on this must say
         * so loudly, because a suite that goes green by not running is worse than one that is red.
         */
        fun unavailableReason(projectRoot: File = locateFieldProjectRoot()): String? {
            val electron = fieldElectronBinary(projectRoot)
            if (!electron.isFile) {
                return "no Electron at ${electron.absolutePath}; run ./gradlew electronInstall"
            }
            val producer = File(projectRoot, "electron/browser-texture-producer.js")
            if (!producer.isFile) return "no producer at ${producer.absolutePath}"
            return null
        }
    }
}

package afield.lang.mojo

import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.buffers.HasBuffer
import afield.graphics.vulkan.buffers.HostMemoryBuffer
import afield.graphics.vulkan.buffers.defaultBuffer
import java.lang.foreign.MemorySegment

/**
 * A [MojoBuffer] on one Vulkan renderer: what makes `m.positions = { mojoBuffer("points") }` work.
 */

/**
 * [MojoBuffer]'s memory as [renderer] draws it.
 *
 * Where the device can import host memory (a Mac) the shader reads Mojo's own pages. Elsewhere each
 * frame that uses the buffer copies it into that frame's own Vulkan buffer first; then a shader's
 * writes do not come back to Mojo. `-Dafield.mojo.share=copy` forces the copy, to compare.
 *
 * Reading in place means Mojo must not write while a submitted frame is still being drawn, so
 * [settle] waits for those frames. A frame being recorded needs no wait: Field records and submits
 * on the main thread, where boxes run, so a box never runs between the two.
 */
internal class MojoVulkanShare(val renderer: Renderer) {

    private var source: MemorySegment? = null
    private var imported: HostMemoryBuffer? = null
    private var copies: FrameBufferGroup? = null
    private var copiedFrame = -1L

    /** The frame that last used the buffer, and the frame count at the last wait: a wait covers every frame before it. */
    @Volatile private var usedAt = -1L
    @Volatile private var settledAt = 0L

    /** Whether shaders read Mojo's memory itself. */
    val inPlace: Boolean = System.getProperty("afield.mojo.share") != "copy" && HostMemoryBuffer.canImport(renderer)

    /** The Vulkan buffer over [pages], whose first [bytes] are the contents, for the frame being recorded. */
    @Synchronized
    fun use(pages: MemorySegment, bytes: Long): HasBuffer {
        if (source !== pages) {
            retire()
            source = pages
        }
        val frame = renderer.frameCounter
        if (inPlace) {
            usedAt = frame
            return imported ?: HostMemoryBuffer(renderer, pages.address(), pages.byteSize()).also { imported = it }
        }
        val group = copies ?: defaultBuffer(name = "mojo") {
            perFrame = true
            size = pages.byteSize()
        }.toBuffer(renderer).also { copies = it; copiedFrame = -1L }
        if (copiedFrame != frame) {
            group.mapAndWrite_bytes { put(pages.asSlice(0, bytes).asByteBuffer()) }
            copiedFrame = frame
        }
        return group
    }

    /** Wait until no submitted frame is still using the memory. Cheap when none has since the last wait. */
    fun settle() {
        val now = renderer.frameCounter
        if (usedAt < settledAt || settledAt >= now || renderer.isClosed) return
        renderer.waitForSubmittedFrames()
        settledAt = now
    }

    private fun retire() {
        imported?.close()
        imported = null
        copies?.buffers?.forEach { it.cleanup() }
        copies = null
    }
}

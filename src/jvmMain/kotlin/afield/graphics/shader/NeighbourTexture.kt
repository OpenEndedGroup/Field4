/**
 * [NeighbourTexture] keeps a shader sampling whatever a neighbouring box currently calls by a name.
 *
 * A shader finds its textures by name once, when its module is built. The box that owns the texture
 * can be run again at any time, and then it puts a new texture under the same name and releases the
 * old one. This is the piece that lets the shader move to the new texture without being launched again.
 */

package afield.graphics.shader

import afield.document.graph.Box
import afield.document.graph.visitParents
import afield.graphics.texture.HasImageView
import afield.graphics.texture.HasImageViewArray
import afield.graphics.texture.PreparesSampledImages
import afield.graphics.vulkan.device.CommandBuffer

/**
 * The texture called [name] in a box above [reader], looked up again each time it is bound.
 *
 * [first] is what the name meant when the module was built, and stays bound while the name is
 * missing, holds something that can't be sampled, or holds a different number of views from the
 * descriptor the module was built with. The lookup is not a tracked property read, so a new texture
 * does not run [reader] again.
 */
internal class NeighbourTexture(
    private val reader: Box,
    private val name: String,
    first: Any,
) : HasImageViewArray, PreparesSampledImages {
    private var current: Any = first
    private val count = viewsOf(first)?.size ?: 0

    private fun latest(): Any {
        val now = supplierOf(reader, name)?.second
        if (now != null && now !== current && viewsOf(now)?.size == count) current = now
        return current
    }

    override val imageViewArray: List<HasImageView>
        get() = viewsOf(latest()).orEmpty()

    override fun prepareSampledImagesFor(command: CommandBuffer) {
        val source = latest()
        (source as? PreparesSampledImages)?.prepareSampledImagesFor(command)
        viewsOf(source).orEmpty().forEach { view ->
            if (view !== source) (view as? PreparesSampledImages)?.prepareSampledImagesFor(command)
        }
    }

    companion object {
        /**
         * [found], or a [NeighbourTexture] following it when it came from a box other than [reader].
         * A box's own textures are left as they were found: running that box rebuilds its modules
         * too, and a box may put several textures under one name in turn, a module for each.
         */
        fun following(reader: Box, name: String, found: Any): HasImageViewArray? {
            val (supplier, value) = supplierOf(reader, name) ?: return null
            return if (supplier === reader || value !== found) null else NeighbourTexture(reader, name, found)
        }

        /** The nearest box, from [reader] upwards, with something to sample under [name]: an array of views before a single one, as `findTextureByNameOrNull` looks. */
        private fun supplierOf(reader: Box, name: String): Pair<Box, Any>? {
            var single: Pair<Box, Any>? = null
            reader.visitParents { box ->
                val value = box.getPropertyRaw(name)
                if (value is HasImageViewArray) return box to value
                if (single == null && value is HasImageView) single = box to value
            }
            return single
        }

        private fun viewsOf(source: Any): List<HasImageView>? = when (source) {
            is HasImageViewArray -> source.imageViewArray
            is HasImageView -> listOf(source)
            else -> null
        }
    }
}

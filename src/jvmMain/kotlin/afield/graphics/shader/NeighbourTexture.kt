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
 * What the name meant last stays bound while the name is missing, or holds something that can't stand
 * in for it. If that texture has been released, because its box was deleted, [blank] is bound instead.
 * The lookup is not a tracked property read, so a new texture does not run [reader] again.
 */
internal class NeighbourTexture(
    private val reader: Box,
    private val name: String,
    first: Any,
    private val released: (HasImageView) -> Boolean = { it.imageView.released },
    private val viewType: (HasImageView) -> Int = { it.imageView.imageViewData.viewType },
    private val blank: HasImageView?,
) : HasImageViewArray, PreparesSampledImages {
    private var current: Any = first
    private val shape = viewsOf(first).map(viewType)

    /** The first of [source]'s views, as many as the descriptor takes; null if they don't fit it, or are gone. */
    private fun usable(source: Any): List<HasImageView>? = viewsOf(source).take(shape.size)
        .takeIf { views -> views.none(released) && views.map(viewType) == shape }

    private fun latest(): List<HasImageView> {
        val now = supplierOf(reader, name)?.second
        if (now != null && now !== current) usable(now)?.let {
            current = now
            return it
        }
        return usable(current) ?: blank?.let { b -> shape.map { b } } ?: viewsOf(current)
    }

    override val imageViewArray: List<HasImageView> get() = latest()

    override fun prepareSampledImagesFor(command: CommandBuffer) {
        val views = latest()
        if (views.firstOrNull() === blank) return
        val source = current
        (source as? PreparesSampledImages)?.prepareSampledImagesFor(command)
        views.forEach { view -> if (view !== source) (view as? PreparesSampledImages)?.prepareSampledImagesFor(command) }
    }

    companion object {
        /**
         * A [NeighbourTexture] following [found] when it came from a box other than [reader], and null
         * when it is [reader]'s own. Running a box rebuilds its modules along with its textures, and a
         * box may put several textures under one name in turn, a module for each.
         */
        fun following(reader: Box, name: String, found: Any, blank: () -> HasImageView?): HasImageViewArray? {
            val (supplier, value) = supplierOf(reader, name) ?: return null
            return if (supplier === reader || value !== found) null else NeighbourTexture(reader, name, found, blank = blank())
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

        private fun viewsOf(source: Any): List<HasImageView> = when (source) {
            is HasImageViewArray -> source.imageViewArray
            is HasImageView -> listOf(source)
            else -> emptyList()
        }
    }
}

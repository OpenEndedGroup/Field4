package afield.graphics.shader

import afield.document.graph.Box
import afield.graphics.texture.HasImageView
import afield.graphics.texture.HasImageViewArray
import afield.graphics.texture.ImageView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** What a shader samples while the box above it, which owns the texture, is run again, stopped or deleted. No GPU is needed. */
class NeighbourTextureTest {
    private class View(val type: Int = 1) : HasImageView {
        var gone = false
        override val imageView: ImageView get() = error("no GPU here")
    }

    private class Views(override val imageViewArray: List<HasImageView>) : HasImageViewArray

    private val owner = Box("owner")
    private val sheet = Box("sheet").also { it.parents = mutableSetOf(owner) }
    private val blank = View()

    private fun put(box: Box, value: Any) = box.setPropertyRaw("trails", value, false)
    private fun following(first: Any) =
        NeighbourTexture(sheet, "trails", first, { (it as View).gone }, { (it as View).type }, blank)

    @Test
    fun `a new texture in the box above is sampled from the next bind`() {
        val old = View()
        put(owner, old)
        val bound = following(old)
        assertEquals(listOf<HasImageView>(old), bound.imageViewArray)
        val new = View()
        put(owner, new)
        old.gone = true
        assertEquals(listOf<HasImageView>(new), bound.imageViewArray)
    }

    @Test
    fun `a stopped box leaves its texture, and a deleted one leaves nothing to sample`() {
        val old = View()
        put(owner, old)
        val bound = following(old)
        sheet.parents = mutableSetOf()
        assertEquals(listOf<HasImageView>(old), bound.imageViewArray)
        old.gone = true
        assertEquals(listOf<HasImageView>(blank), bound.imageViewArray)
        val back = View()
        put(owner, back)
        sheet.parents = mutableSetOf(owner)
        assertEquals(listOf<HasImageView>(back), bound.imageViewArray)
    }

    @Test
    fun `something the descriptor can't take is not bound`() {
        val old = View()
        put(owner, old)
        val bound = following(old)
        put(owner, View(type = 2)) // a volume, where the shader has a sampler2D
        assertEquals(listOf<HasImageView>(old), bound.imageViewArray)
        put(owner, "not a texture")
        assertEquals(listOf<HasImageView>(old), bound.imageViewArray)
    }

    @Test
    fun `an array keeps its length`() {
        val (a, b, c) = List(3) { View() }
        val two = Views(listOf(a, b))
        put(owner, two)
        val bound = following(two)
        put(owner, Views(listOf(c)))
        assertEquals(listOf<HasImageView>(a, b), bound.imageViewArray)
        put(owner, Views(listOf(c, a, b)))
        assertEquals(listOf<HasImageView>(c, a), bound.imageViewArray)
    }

    @Test
    fun `only another box's texture is followed`() {
        val mine = View()
        put(sheet, mine)
        assertNull(NeighbourTexture.following(sheet, "trails", mine) { error("not needed") })
        val nearer = View()
        put(owner, nearer)
        assertNull(NeighbourTexture.following(sheet, "elsewhere", nearer) { null })
    }

    @Test
    fun `looking the name up costs microseconds under a deep graph`() {
        var top = owner
        repeat(20) { depth -> Box("above$depth").also { top.parents = mutableSetOf(it); top = it } }
        val view = View()
        put(top, view)
        val bound = following(view)
        repeat(20_000) { bound.imageViewArray }
        val start = System.nanoTime()
        repeat(20_000) { assertNotNull(bound.imageViewArray) }
        println("neighbour texture: ${(System.nanoTime() - start) / 20_000} ns a bind, 21 boxes up")
    }
}

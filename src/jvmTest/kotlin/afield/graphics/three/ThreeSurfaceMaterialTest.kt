package afield.graphics.three

import afield.geometry.mesh.icosphereMesh
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class ThreeSurfaceMaterialTest {
    private val wax = ThreeSurfaceMaterial(
        color = floatArrayOf(0.9f, 0.85f, 0.75f),
        subsurface = 0.9f,
        subsurfaceColor = floatArrayOf(0.95f, 0.8f, 0.7f),
        subsurfaceRadius = 0.08f,
    )

    @Test
    fun `subsurface settings reach the viewer payload`() {
        val payload = ThreeSceneBuilder(48).apply {
            mesh(icosphereMesh(subdivisions = 1), wireframe = false, material = wax)
            studio(pathTrace = true)
        }.payload("subsurface")
        val material = payload.drawables.single().style.material!!
        assertEquals(0.9f, material.subsurface)
        assertEquals(0.08f, material.subsurfaceRadius)

        val json = Json.parseToJsonElement(Json.encodeToString(ThreeSurfaceMaterial.serializer(), wax)).jsonObject
        assertEquals(0.9f, json.getValue("subsurface").jsonPrimitive.float)
        assertEquals(0.08f, json.getValue("subsurfaceRadius").jsonPrimitive.float)
        assertEquals(3, json.getValue("subsurfaceColor").jsonArray.size)
    }

    @Test
    fun `an opaque material sends no subsurface fields`() {
        val json = Json.parseToJsonElement(Json.encodeToString(ThreeSurfaceMaterial.serializer(), ThreeSurfaceMaterial())).jsonObject
        assertFalse("subsurface" in json)
        assertNull(ThreeSurfaceMaterial().subsurfaceColor)
    }

    @Test
    fun `subsurface takes part in equality`() {
        assertEquals(wax, wax.copy(subsurfaceColor = floatArrayOf(0.95f, 0.8f, 0.7f)))
        assertNotEquals(wax, wax.copy(subsurface = 0.5f))
        assertNotEquals(wax, wax.copy(subsurfaceColor = null))
        assertNotEquals(wax.copy(subsurfaceColor = null), wax)
        assertNotEquals(wax, wax.copy(subsurfaceRadius = 0.2f))
    }

    @Test
    fun `subsurface amounts outside 0 to 1 and non-positive radii are rejected`() {
        assertFailsWith<IllegalArgumentException> { ThreeSurfaceMaterial(subsurface = 1.5f) }
        assertFailsWith<IllegalArgumentException> { ThreeSurfaceMaterial(subsurface = -0.1f) }
        assertFailsWith<IllegalArgumentException> { ThreeSurfaceMaterial(subsurfaceRadius = 0f) }
    }
}

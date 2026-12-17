package afield.graphics.vulkan.targets

import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.AutoDisposer
import afield.runtime.lifecycle.LedgerSlot
import afield.runtime.lifecycle.LifecycleKinds
import afield.runtime.lifecycle.LifecycleLedger
import afield.runtime.lifecycle.Ownership
import afield.runtime.lifecycle.Runloop
import afield.runtime.lifecycle.inMain
import java.util.IdentityHashMap

/**
 * Ownership for the modules a box puts into a renderer's target maps, which is what
 * `renderer += "name" to module` records so that something can take the module out again.
 *
 * The map belongs to the renderer and the module to the box that compiled it, a split the map alone
 * cannot express: a deleted box's module would otherwise go on drawing, holding the snippet
 * classloader that built it. Each put therefore files a lifecycle claim under
 * [afield.runtime.lifecycle.ReleasePolicy.KEYED], so stopping the box leaves the module drawing, a
 * re-run under the same name replaces it, and retiring the box (delete, document close) removes it.
 * The claim is filed under the renderer as well, and disposing the renderer ends the ones whose
 * device has gone.
 */

/**
 * Put [value] into this render-target map under [name] — what `renderer += "name" to module` does —
 * and record it in the lifecycle ledger against the box that is executing.
 *
 * The map belongs to the renderer, not to the box, so nothing used to take a box's module back out:
 * deleting the box left it drawing, and pinned the snippet classloader that built it. The claim is
 * [afield.runtime.lifecycle.ReleasePolicy.KEYED]: stopping the box leaves the module drawing, a re-run that puts
 * something under the same name replaces it, and retiring the box (delete, document close) removes it.
 * The ledger entry's release removes the entry only if it still holds [value] — a later run, or
 * another box, may have put something else under the same name — and does so on the main runloop,
 * which is where the render loop walks these maps.
 *
 * [renderer] is the renderer whose target the map belongs to (any identity token will do). The
 * claim is also filed under it, so that [releaseOwnedModulesOf] can end it when that renderer is
 * disposed: the module dies with the device, and the ownership would otherwise stay live, keeping
 * the module and its snippet classloader, until the box that put it there retired.
 */
internal fun <V : Any> MutableMap<String, V>.putOwned(name: String, value: V, renderer: Any? = null) {
    this[name] = value
    val map = this
    val ownership = LifecycleLedger.claim(
        LifecycleKinds.RENDER_MODULE,
        name,
        slot = LedgerSlot(map, name),
        live = { map[name] === value },
        release = {
            val remove = { if (map[name] === value) map.remove(name) }
            if (Runloop.isMainThread) remove() else inMain { remove() }
        },
    )
    if (renderer != null) OwnedModulesByRenderer.file(renderer, ownership)
}

/**
 * Close every render-module ownership [putOwned] filed under [renderer], which takes each module out
 * of its target map and out of the owning box's run scope. Called when the renderer is disposed.
 * Returns how many were still live.
 */
internal fun releaseOwnedModulesOf(renderer: Any): Int {
    val owned = OwnedModulesByRenderer.take(renderer)
    var live = 0
    owned.forEach { if (it.isLive) live++; it.close() }
    return live
}

/** How many live render-module ownerships are filed under [renderer]. */
internal fun ownedModuleCount(renderer: Any): Int = OwnedModulesByRenderer.live(renderer)

private object OwnedModulesByRenderer {
    private val byRenderer = IdentityHashMap<Any, MutableList<Ownership>>()

    fun file(renderer: Any, ownership: Ownership) = synchronized(this) {
        val list = byRenderer.getOrPut(renderer) { ArrayList() }
        // Pruned as it grows, so a renderer that lives through many re-runs does not collect the
        // ownerships its re-runs superseded.
        list.removeAll { !it.isLive }
        list.add(ownership)
    }

    fun take(renderer: Any): List<Ownership> = synchronized(this) { byRenderer.remove(renderer).orEmpty() }

    fun live(renderer: Any): Int = synchronized(this) { byRenderer[renderer]?.count { it.isLive } ?: 0 }
}

/**
 * Keyed ownership for the GPU memory a simulation allocates — its buffers, images, views and
 * samplers — so that re-running the box that builds it gives the old allocation back.
 *
 * The modules such a simulation registers are keyed by name, so a re-run replaces them; the buffers
 * and images they drew from were left to the garbage collector, which does not see GPU memory and so
 * may not run for many re-runs. A million-agent physarum held 17.7 MB more VMA memory (3 buffers,
 * 18 Vulkan objects) after every re-run until something else forced a collection.
 *
 * Start a collection before the first allocation and hand it here once construction is done:
 * ```
 * private val gpu = AutoDisposer.beginCollecting()   // first property, so it sees every allocation
 * init { …; ownGpuResources(renderer, "physarum:${settings.name}", gpu) }
 * ```
 * Building another simulation under the same [key] on the same [renderer] releases the previous
 * one's resources through the renderer's retirement queue — after the new one has registered its
 * modules under the same names, so nothing still drawing binds them. The claim is
 * [afield.runtime.lifecycle.ReleasePolicy.KEYED] in the executing box's run scope: a stop leaves the
 * simulation running, deleting the box releases it, and so does disposing the renderer.
 *
 * Only per-object kinds are taken: buffers, images, views, samplers, fences, and the pipelines and
 * descriptor-set layouts of the modules the build made (which the re-run's same-named modules have
 * replaced). Process-wide pools such as the shared timestamp pool are never taken. A kind is safe
 * here when the first build and every later one add the same count of it — a cached object would
 * appear only in the first.
 * Returns the ownership; closing it releases the resources at once.
 */
fun ownGpuResources(renderer: Renderer, key: String, collection: AutoDisposer.Collection): Ownership {
    val tokens = collection.finish().filter { token ->
        val name = AutoDisposer.nameOf(token)
        PER_OBJECT_PREFIXES.any { name.startsWith(it) }
    }
    val slot = LedgerSlot(renderer, "gpu:$key")
    // Close the previous holder first: once the new claim takes the slot, its close would skip the release.
    synchronized(GpuResourceHolders) { GpuResourceHolders.map.remove(slot) }?.close()
    val ownership = LifecycleLedger.claim(
        LifecycleKinds.GPU_RESOURCES,
        key,
        slot = slot,
        release = {
            // The release runs only while this claim still holds the slot, so the entry is this one's.
            synchronized(GpuResourceHolders) { GpuResourceHolders.map.remove(slot) }
            AutoDisposer.release(tokens) { r ->
                if (renderer.isClosed) r.run() else renderer.cleanup.add(r)
            }
        },
    )
    synchronized(GpuResourceHolders) { GpuResourceHolders.map[slot] = ownership }
    OwnedModulesByRenderer.file(renderer, ownership)
    return ownership
}

/**
 * The same keyed ownership for a simulation that already knows how to release itself: [resources]
 * is closed when another build claims [key] on [renderer], when the box that built it is deleted, or
 * when the renderer is disposed — and not when the box merely runs again or stops, so one kept with
 * `once { }` survives re-runs. [resources] must defer whatever the GPU may still be using (through
 * [Renderer.cleanup]) itself. Returns the ownership; closing it closes [resources] at once.
 */
fun ownGpuResources(renderer: Renderer, key: String, resources: AutoCloseable): Ownership {
    val slot = LedgerSlot(renderer, "gpu:$key")
    synchronized(GpuResourceHolders) { GpuResourceHolders.map.remove(slot) }?.close()
    val ownership = LifecycleLedger.claim(
        LifecycleKinds.GPU_RESOURCES,
        key,
        slot = slot,
        release = {
            synchronized(GpuResourceHolders) { GpuResourceHolders.map.remove(slot) }
            resources.close()
        },
    )
    synchronized(GpuResourceHolders) { GpuResourceHolders.map[slot] = ownership }
    OwnedModulesByRenderer.file(renderer, ownership)
    return ownership
}

private val PER_OBJECT_PREFIXES = listOf(
    "VulkanBuffer(", "Image(", "ImageView(", "TextureSampler(", "Fence",
    "ModulePipeline(", "ComputePipeline(", "MeshPipeline(", "DescriptorSetLayout", "GpuPassProbe",
)

private object GpuResourceHolders {
    val map = HashMap<LedgerSlot, Ownership>()
}

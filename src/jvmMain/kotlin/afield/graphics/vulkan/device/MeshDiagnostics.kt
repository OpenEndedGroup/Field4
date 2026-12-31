package afield.graphics.vulkan.device

import org.lwjgl.vulkan.VK10
import org.lwjgl.vulkan.VkDebugUtilsMessengerCallbackDataEXT
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

/** Match synchronous driver messages before there is a pipeline handle. Later callbacks
 * can identify a live module through a named pipeline or shader handle. Never retain a box. */
internal class MeshDiagnostics(
    private val owner: String,
    private val report: (String, Throwable?) -> Unit
) {
    private val delivered = ConcurrentHashMap.newKeySet<String>()

    fun enter(): MeshDiagnostics? = current.get().also { current.set(this) }

    fun leave(previous: MeshDiagnostics?) {
        if (previous == null) current.remove() else current.set(previous)
    }

    fun register(pipeline: Long, task: Long, mesh: Long, fragment: Long) {
        val ref = WeakReference(this)
        owners[Key(VK10.VK_OBJECT_TYPE_PIPELINE, pipeline)] = ref
        for (shader in longArrayOf(task, mesh, fragment)) {
            if (shader != 0L) owners[Key(VK10.VK_OBJECT_TYPE_SHADER_MODULE, shader)] = ref
        }
    }

    private data class Key(val type: Int, val handle: Long)

    companion object {
        private val current = ThreadLocal<MeshDiagnostics>()
        private val owners = ConcurrentHashMap<Key, WeakReference<MeshDiagnostics>>()

        fun forget(pipeline: Long, task: Long, mesh: Long, fragment: Long) {
            owners.remove(Key(VK10.VK_OBJECT_TYPE_PIPELINE, pipeline))
            for (shader in longArrayOf(task, mesh, fragment))
                owners.remove(Key(VK10.VK_OBJECT_TYPE_SHADER_MODULE, shader))
        }

        fun deliver(cb: VkDebugUtilsMessengerCallbackDataEXT, message: String): Boolean {
            val recipient = current.get() ?: cb.pObjects()?.let { objects ->
                (0 until cb.objectCount()).firstNotNullOfOrNull { i ->
                    val obj = objects[i]
                    owners[Key(obj.objectType(), obj.objectHandle())]?.get()
                }
            } ?: return false
            // A broken draw can repeat at display rate. Never unwind through a Vulkan callback.
            if (recipient.delivered.size < 32 && recipient.delivered.add(message)) {
                runCatching { recipient.report("${recipient.owner}\n$message", null) }
                    .onFailure { return false }
            }
            return true
        }
    }
}

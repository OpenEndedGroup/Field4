package afield.examples.four

import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.device.GpuChoice
import afield.graphics.vulkan.device.PhysicalDevice
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.gpu-choice.smoke
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.GpuChoiceSmoke
tags: [smoke, four, gpu, multigpu]
timeoutSec: 180
expect:
  exitCode: 0
  stdoutContains:
    - "gpu choice smoke PASSED"
*/
/**
 * Two renderers in one JVM, each on the GPU it names with a [GpuChoice], drawing frames in turn.
 *
 * This is the first step towards one card per eye: the cards in such a rig report the same name, so
 * a renderer has to be able to say which one it wants by position or UUID. The smoke opens one
 * renderer with the default choice, a second on a *different* device when the loader lists one it
 * can open, and on the same device otherwise, so it means something on a one-GPU machine too:
 * two Vulkan instances and devices living side by side in one process. Each renderer must report
 * the device it was asked for, and both must draw frames. A choice naming a device that is not
 * there must be refused with the list of devices, never quietly given the first card.
 *
 * On macOS Field pins one driver, so the loader lists one device. To rehearse with two, hand the
 * loader both manifests (`VK_DRIVER_FILES=<MoltenVK_icd.json>:<kosmickrisp_icd.json>`): they are two
 * devices with the same name, as two identical cards are.
 */
object GpuChoiceSmoke {
    private const val FRAMES = 30

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        var failures = 0
        fun check(ok: Boolean, what: String) {
            println((if (ok) "ok   " else "FAIL ") + what)
            if (!ok) failures++
        }

        val windowA = Window("GPU choice A")
        val a = Renderer(windowA)
        val aIndex = a.physicalDevice.enumerationIndex
        val count = MemoryStack.stackPush().use { stack ->
            val n = stack.mallocInt(1)
            VK10.vkEnumeratePhysicalDevices(a.instance.vkInstance, n, null)
            n[0]
        }
        println("renderer A on ${a.physicalDevice.describe()}; loader lists $count device(s)")

        // A second renderer on another device if one opens, else on A's own.
        val windowB = Window("GPU choice B")
        var b: Renderer? = null
        for (i in (0 until count).filter { it != aIndex } + aIndex) {
            b = runCatching { Renderer(windowB, gpu = GpuChoice.Index(i)) }
                .onFailure { println("device #$i would not open a renderer: ${it.message?.lineSequence()?.first()}") }
                .getOrNull()
            if (b != null) {
                check(b.physicalDevice.enumerationIndex == i, "renderer B opened the device it chose (#$i)")
                break
            }
        }
        if (b == null) {
            println("gpu choice smoke FAILED (no second renderer)")
            exitProcess(1)
        }
        println("renderer B on ${b.physicalDevice.describe()}" +
            if (b.physicalDevice.enumerationIndex == aIndex) " (same device as A: the loader offered no other)" else " (a different device from A)")

        // Choosing by UUID finds the same device, unless two devices share it (two drivers of one GPU can).
        val uuid = b.physicalDevice.deviceUuid
        if (uuid.isNotEmpty()) {
            val byUuid = runCatching { PhysicalDevice.createPhysicalDevice(b.instance, null, GpuChoice.Uuid(uuid)) }
            byUuid.onSuccess {
                check(it.enumerationIndex == b.physicalDevice.enumerationIndex, "choosing by uuid $uuid finds #${it.enumerationIndex}")
                it.cleanup()
            }.onFailure {
                check(it.message?.contains("choose by index") == true, "a uuid two devices share is refused as ambiguous: ${it.message?.lineSequence()?.first()}")
            }
        }

        // Two devices with one name (two identical cards; two drivers of one GPU) make a name ambiguous.
        if (b.physicalDevice.enumerationIndex != aIndex && b.physicalDevice.deviceName == a.physicalDevice.deviceName) {
            val byName = runCatching { PhysicalDevice.createPhysicalDevice(a.instance, null, GpuChoice.Name(a.physicalDevice.deviceName)) }
            byName.getOrNull()?.cleanup()
            check(byName.exceptionOrNull()?.message?.contains("choose by index") == true,
                "choosing '${a.physicalDevice.deviceName}', the name both devices report, is refused as ambiguous")
        }

        // A device that is not there is refused, and the refusal lists what is.
        val missing = runCatching { PhysicalDevice.createPhysicalDevice(a.instance, null, GpuChoice.Index(count + 5)) }
        check(missing.isFailure && missing.exceptionOrNull()?.message?.contains("Vulkan devices here") == true,
            "choosing #${count + 5} is refused with the device list")

        // Both draw, in turn, from one thread: the lockstep the two-eye loop will use.
        var drawn = 0
        runCatching {
            repeat(FRAMES) {
                windowA.pollEvents(); a.render()
                windowB.pollEvents(); b.render()
                drawn++
            }
        }.onFailure { println("rendering stopped after $drawn frame pairs: $it") }
        check(drawn == FRAMES, "both renderers drew $FRAMES frames each, alternating")

        runCatching { b.cleanup() }.onFailure { check(false, "renderer B cleanup: $it") }
        runCatching { a.cleanup() }.onFailure { check(false, "renderer A cleanup: $it") }
        windowB.cleanup()
        windowA.cleanup()

        if (failures > 0) {
            println("gpu choice smoke FAILED ($failures)")
            exitProcess(1)
        }
        println("gpu choice smoke PASSED")
        exitProcess(0)
    }
}

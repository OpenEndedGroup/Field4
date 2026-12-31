package afield.graphics.vulkan.util

import afield.runtime.NativeArea
import afield.runtime.NativeCapability
import java.io.File

/** The private ICD is never added to the loader's system search path. */
object KosmicKrispMesh : NativeCapability {
    override val name = "kosmicKrispMesh"
    override val title = "KosmicKrisp task and mesh shaders (experimental)"
    override val area = NativeArea.GRAPHICS
    override val docsPage = "afield_four_graphics.md"
    override val buildTask = "buildKosmicKrispMeshNative"
    override val install = mapOf("macos" to listOf(
        "# Apple silicon, macOS 26+, Xcode 26+ and LunarG Vulkan SDK 1.4.363+ with validation layers.",
        "brew install bison llvm spirv-llvm-translator spirv-tools pkgconf ninja",
        "./gradlew $buildTask",
        "AFIELD_VULKAN_DRIVER=kosmickrisp-mesh ./field.sh"
    ))
    val manifest: File get() {
        val home = System.getenv("AFIELD_KK_MESH_HOME")?.let(::File)
            ?: File(System.getProperty("user.home"), ".afield/kosmickrisp-mesh")
        // Resolve once for this lookup so a later installation cannot switch
        // the library under a running process.
        return File(home, "current/icd.json").canonicalFile
    }
    override val location: String? get() = runCatching {
        val file = manifest
        file.path.takeIf { file.isFile && File(file.parentFile, "libvulkan_kosmickrisp.dylib").isFile &&
            File(file.parentFile, "survey.json").isFile }
    }.getOrNull()
    override val isAvailable get() = location != null
    override fun describe() = location ?: "Build the private experimental Vulkan driver with ./gradlew $buildTask."
}

package afield.setup

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FirstRunTest {
    @Test fun homebrewFailureNamesTheInterruptedLinkRecovery() {
        assertTrue(installFailureAdvice("brew").any { "brew unlink" in it && "Cannot link" in it })
        assertTrue(installFailureAdvice("apt-get").isEmpty())
    }
    @Test fun browserOnlyWithoutExtrasDoesNotRequireCompilersOrDesktopPackages() {
        assertTrue(packagePlan("apt-get", false, setOf("g++", "cmake"), emptySet(), true).commands.isEmpty())
    }
    @Test fun ubuntuAndDebianT64TransitionsUseTheCorrectDesktopNames() {
        assertTrue(usesT64Packages("ID=ubuntu\nVERSION_ID=\"24.04\"\n"))
        assertTrue(usesT64Packages("ID=debian\nVERSION_ID=\"13\"\n"))
        assertFalse(usesT64Packages("ID=ubuntu\nVERSION_ID=\"22.04\"\n"))
        assertFalse(usesT64Packages("ID=debian\nVERSION_ID=\"12\"\n"))
        assertFalse(usesT64Packages("ID=arch\n"))
    }
    @Test fun ubuntuDesktopUsesT64NamesAndPythonIsSeparateFromJep() {
        val plan = packagePlan("apt-get", true, setOf("g++"), setOf("python"), true)
        val argv = plan.commands.single()
        assertTrue("libgtk-3-0t64" in argv && "libasound2t64" in argv)
        assertTrue("build-essential" in argv && "python3-dev" in argv)
        assertFalse("jep" in argv)
        assertTrue(plan.notes.any { "not JEP" in it })
    }
    @Test fun archDoesNotPerformAPartialUpgradeOrForceApproval() {
        val argv = packagePlan("pacman", true, setOf("cmake"), emptySet(), false).commands.single()
        assertEquals(listOf("sudo", "pacman", "-S", "--needed", "--"), argv.take(5))
        assertFalse(argv.any { it in setOf("--noconfirm", "-Sy") })
    }
    @Test fun archDesktopAndVulkanAlreadyInstalledProposeNoTransaction() {
        val proposed = packagePlan("pacman", true, emptySet(), setOf("vulkan"), false)
        val installed = setOf("gtk3", "nss", "alsa-lib", "mesa", "libxkbcommon", "vulkan-icd-loader", "vulkan-tools")
        val filtered = omitInstalledPacmanPackages(proposed, installed)
        assertTrue(filtered.commands.isEmpty())
        assertFalse(filtered.notes.any { it.startsWith("Use a fully updated Arch system.") })
    }
    @Test fun archMixedPlanKeepsOnlyMissingPackagesAndPreservesConfirmation() {
        val proposed = packagePlan("pacman", true, emptySet(), setOf("vulkan"), false)
        val filtered = omitInstalledPacmanPackages(proposed, setOf("gtk3", "nss", "alsa-lib", "mesa", "libxkbcommon", "vulkan-icd-loader"))
        assertEquals(listOf("sudo", "pacman", "-S", "--needed", "--", "vulkan-tools"), filtered.commands.single())
        val apt = packagePlan("apt-get", true, emptySet(), emptySet(), false)
        assertEquals(apt, omitInstalledPacmanPackages(apt, emptySet()))
    }
    @Test fun unsupportedPackageManagerProducesGuidanceAndNoShellCommand() {
        val plan = packagePlan(null, true, setOf("git-lfs"), setOf("python", "vulkan"), false)
        assertTrue(plan.commands.isEmpty())
        assertTrue(plan.notes.any { "git-lfs" in it })
    }
    @Test fun aMacWithoutHomebrewIsToldHowToGetCommandLineToolsAndGitLfs() {
        val plan = packagePlan(null, true, setOf("git-lfs", "xcrun"), emptySet(), false, platform = "mac")
        assertTrue(plan.commands.isEmpty())
        assertTrue(plan.notes.any { "xcode-select --install" in it }, plan.notes.toString())
        assertTrue(plan.notes.any { "https://git-lfs.com" in it }, plan.notes.toString())
        assertFalse(plan.notes.any { "platform's package manager" in it }, plan.notes.toString())
    }
    @Test fun missingXcrunIsNamedAsCommandLineTools() {
        assertEquals("Apple Command Line Tools", toolLabel("xcrun"))
        assertEquals("git-lfs", toolLabel("git-lfs"))
    }
    @Test fun nativeExtrasNeedCompilersEvenInBrowserMode() {
        val plan = packagePlan("apt-get", false, setOf("cmake", "g++"), setOf("ceres", "csound"), true)
        val argv = plan.commands.single()
        assertTrue("cmake" in argv && "build-essential" in argv)
        assertTrue("libsndfile1-dev" in argv && "flex" in argv && "bison" in argv)
        assertFalse("libgtk-3-0t64" in argv)
    }
    @Test fun cargoAndMacLibraryChoicesHaveTheirOwnPrerequisites() {
        val argv = packagePlan("brew", false, setOf("cargo", "cmake"), setOf("paint", "ceres", "manifold", "lua"), false).commands.single()
        assertTrue(setOf("rust", "cmake", "manifold", "luajit").all { it in argv })
    }
    @Test fun paintRejectsPre2024RustToolchainsBeforeRunningItsBuild() {
        assertFalse(supportsRust2024("cargo 1.75.0 (abc 2023-12-28)"))
        assertFalse(supportsRust2024("rustc 1.84.1 (abc 2025-01-30)"))
        assertFalse(supportsRust2024("not installed"))
        assertTrue(supportsRust2024("cargo 1.85.0 (abc 2025-02-20)"))
        assertTrue(supportsRust2024("rustc 1.97.0 (abc 2026-07-09)"))
        assertFalse(supportsRustAtLeast("cargo 1.94.0", 95))
        assertTrue(supportsRustAtLeast("cargo 1.95.0", 95))
    }
    @Test fun selectionKeepsLegacyNumbersAndRejectsArbitraryCommands() {
        assertEquals(setOf("vulkan", "python", "ceres"), selectedExtras("1, 2 ceres"))
        assertEquals(emptySet(), selectedExtras(""))
        assertFailsWith<IllegalArgumentException> { selectedExtras("0") }
        assertFailsWith<IllegalArgumentException> { selectedExtras("ceres;touch /tmp/wrong") }
    }
    @Test fun platformSpecificBuildsNeverLeakIntoOtherPlatforms() {
        assertTrue(preparationCommands(setOf("syphon", "csound"), "windows").isEmpty())
        assertTrue(preparationCommands(setOf("syphon"), "linux").isEmpty())
        val command = preparationCommands(setOf("ceres", "tetgen", "libpd"), "windows").single()
        assertEquals(listOf("cmd.exe", "/d", "/c", "gradlew.bat"), command.take(4))
        assertTrue("buildCeresRedistributable" in command && "buildTetgenNative" in command && "buildLibpdNative" in command)
        assertEquals(setOf("python", "cmake", "cl"), extraTools(setOf("ceres"), "windows"))
    }
    @Test fun patchyBuildRunsOnlyWhenSelectedOnEachPlatform() {
        for (platform in listOf("mac", "linux", "windows")) {
            assertTrue(preparationCommands(emptySet(), platform).isEmpty())
            val command = preparationCommands(setOf("patchy-web"), platform).single()
            assertEquals("buildPatchyWeb", command.last())
            assertTrue("cmake" in extraTools(setOf("patchy-web"), platform))
        }
    }
    @Test fun largeModelAndInterpreterSetupsRemainExplicitSeparateRecipes() {
        assertTrue(preparationCommands(setOf("cv", "voice", "diffusion", "audio-ai", "kratos", "tracker", "transport", "opendlssnr", "ardy", "closd"), "linux").isEmpty())
        assertFalse(extraTools(setOf("syphon"), "windows").contains("xcrun"))
    }
    @Test fun sentenceParserPreparationIsExplicitAndKeepsLegacyChoices() {
        assertTrue(preparationCommands(emptySet(), "linux").isEmpty())
        assertEquals(setOf("vulkan", "python"), selectedExtras("1 2"))
        for (platform in listOf("linux", "mac", "windows")) {
            assertEquals("prepareSentenceParser", preparationCommands(setOf("sentences"), platform).single().last())
            assertTrue("uv" in extraTools(setOf("sentences"), platform))
        }
    }
    @Test fun noveltyPreparationIsExplicitAndAppended() {
        assertEquals("novelty", extrasCatalog[extrasCatalog.size - 4].id)
        for (platform in listOf("linux", "mac", "windows")) {
            assertEquals("prepareNovelty", preparationCommands(setOf("novelty"), platform).single().last())
            assertTrue("uv" in extraTools(setOf("novelty"), platform))
        }
        val root = File(System.getProperty("java.io.tmpdir"), "field-setup-checkout").absoluteFile
        assertTrue(artifactCandidates(root, "novelty", "mac").single().path.replace('\\', '/').endsWith("optional/novelty/.venv/bin/novelty"))
        assertTrue(artifactCandidates(root, "novelty", "windows").single().path.replace('\\', '/').endsWith("optional/novelty/.venv/Scripts/novelty.exe"))
    }
    @Test fun voiceInstallsSoxAndNodeEverywhereAndIsAppended() {
        assertEquals("talk", extrasCatalog[extrasCatalog.size - 2].id)
        assertTrue(preparationCommands(setOf("talk"), "mac").isEmpty())
        assertEquals(listOf("brew", "install", "--", "sox", "node"),
            packagePlan("brew", false, setOf("node", "sox"), setOf("talk"), false, "mac").commands.single())
        val apt = packagePlan("apt-get", false, setOf("node", "sox"), setOf("talk"), true, "linux")
        assertTrue(apt.commands.single().containsAll(listOf("sox", "libsox-fmt-mp3", "nodejs")))
        assertTrue(apt.notes.any { "23.5" in it })
        val winget = packagePlan("winget", false, setOf("node", "sox"), setOf("talk"), false, "windows").commands
        assertTrue(winget.any { "ChrisBagwell.SoX" in it } && winget.any { "OpenJS.NodeJS.LTS" in it })
    }
    @Test fun meshoptimizerPreparationIsExplicitAndAppended() {
        assertEquals("meshoptimizer", extrasCatalog[extrasCatalog.size - 3].id)
        for (platform in listOf("linux", "mac", "windows")) {
            assertEquals("prepareMeshoptimizer", preparationCommands(setOf("meshoptimizer"), platform).single().last())
        }
        val root = File(System.getProperty("java.io.tmpdir"), "field-setup-checkout").absoluteFile
        assertTrue(artifactCandidates(root, "meshoptimizer", "mac").single().path.replace('\\', '/').endsWith("build/meshoptimizer/liblwjgl_meshoptimizer.dylib"))
        assertTrue(artifactCandidates(root, "meshoptimizer", "windows").single().path.replace('\\', '/').endsWith("build/meshoptimizer/lwjgl_meshoptimizer.dll"))
    }
    @Test fun mojoPreparationIsExplicitAppendedAndSkipsWindows() {
        assertEquals("mojo", extrasCatalog.last().id)
        for (platform in listOf("linux", "mac")) {
            assertEquals("prepareMojo", preparationCommands(setOf("mojo"), platform).single().last())
            assertTrue("uv" in extraTools(setOf("mojo"), platform))
        }
        assertTrue(preparationCommands(setOf("mojo"), "windows").isEmpty())
        val root = File(System.getProperty("java.io.tmpdir"), "field-setup-checkout").absoluteFile
        assertTrue(artifactCandidates(root, "mojo", "mac", emptyMap()).single().path.replace('\\', '/').endsWith(".afield/mojo/.venv/bin/mojo"))
        val custom = File(System.getProperty("java.io.tmpdir"), "elsewhere/mojo").absoluteFile
        assertEquals(listOf(custom), artifactCandidates(root, "mojo", "linux", mapOf("AFIELD_MOJO" to custom.path)))
    }
    @Test fun nativeArtifactChecksHonorOverridesAndWindowsOutputLayouts() {
        val root = File(System.getProperty("java.io.tmpdir"), "field-setup-checkout").absoluteFile
        val override = File(System.getProperty("java.io.tmpdir"), "external/custom-ceres.so").absoluteFile
        assertEquals(listOf(override), artifactCandidates(root, "ceres", "linux", mapOf("AFIELD_CERES_LIBRARY" to override.path)))
        assertTrue(artifactCandidates(root, "tetgen", "windows", emptyMap()).any { it.path.replace('\\', '/').endsWith("Release/field_tetgen_jvm.dll") })
        assertTrue(artifactCandidates(root, "opennurbs", "mac", emptyMap()).first().path.replace('\\', '/').endsWith("build/field-opennurbs/build/libfield_opennurbs_jvm.dylib"))
        assertEquals("buildOpenNurbsNative", preparationCommands(setOf("opennurbs"), "mac").single().last())
        assertTrue(artifactCandidates(root, "libpd", "windows", emptyMap()).all { it.name == "libpd-multi.dll" })
        assertTrue(artifactCandidates(root, "python", "linux", emptyMap()).isEmpty())
        assertTrue(artifactCandidates(root, "solidcraft", "mac", emptyMap()).single().path.replace('\\', '/').endsWith("build/native/solidcraft/libfield_solidcraft_jvm.dylib"))
    }
    @Test fun everyCatalogGuideAndPreparationTaskExistsInThisCheckout() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "field.sh").isFile }
        val build = File(root, "build.gradle.kts").readText()
        assertEquals(extrasCatalog.size, extrasCatalog.map { it.id }.toSet().size)
        for (extra in extrasCatalog) {
            assertTrue(File(root, extra.guide).isFile, "Missing guide for ${extra.id}: ${extra.guide}")
            extra.task?.let { assertTrue("\"$it\"" in build, "Missing preparation task for ${extra.id}: $it") }
        }
    }
}

class WiVRnPreparationTest {
    @kotlin.test.Test fun macPreparationUsesTheInstallerRatherThanTheFieldBuild() {
        kotlin.test.assertEquals(
            listOf(listOf("python3", "tools/field_wivrn_macos.py", "--prepare")),
            preparationCommands(setOf("wivrn-macos"), "mac"),
        )
        kotlin.test.assertTrue(preparationCommands(setOf("wivrn-macos"), "linux").isEmpty())
        kotlin.test.assertTrue(preparationCommands(setOf("wivrn-macos"), "windows").isEmpty())
    }

    @kotlin.test.Test fun kosmicKrispPreparationAlsoBuildsThePatchedRuntime() {
        kotlin.test.assertEquals(
            listOf(listOf("python3", "tools/field_wivrn_macos.py", "--prepare", "--kosmickrisp")),
            preparationCommands(setOf("wivrn-macos-kk"), "mac"),
        )
        kotlin.test.assertTrue(preparationCommands(setOf("wivrn-macos-kk"), "linux").isEmpty())
        kotlin.test.assertTrue("brew" in extraTools(setOf("wivrn-macos-kk"), "mac"))
    }

    @kotlin.test.Test fun macWiVRnDoesNotReinstallAvailablePythonOrCommandLineTools() {
        val plan = packagePlan("brew", true, setOf("cmake"),
            setOf("openxr", "slug", "wivrn-macos"), false, "mac")
        kotlin.test.assertEquals(listOf(listOf("brew", "install", "--", "cmake")), plan.commands)
        kotlin.test.assertFalse(plan.notes.any { "xcode-select" in it })
        val ready = packagePlan("brew", true, emptySet(), setOf("wivrn-macos"), false, "mac")
        kotlin.test.assertTrue(ready.commands.isEmpty())
    }

    @kotlin.test.Test fun macCanSelectMissingBrewPrerequisitesAndInstallThem() {
        val choices = featureOptions("mac", { it !in setOf("cmake", "python3") },
            nvidia = false, rustErrors = emptyList(), solidcraftErrors = emptyList(), homebrew = true)
        val choice = choices.single { it.extra.id == "wivrn-macos" }
        kotlin.test.assertTrue(choice.enabled)
        val plan = packagePlan("brew", false, choice.missing.toSet(), setOf("wivrn-macos"), false, "mac")
        kotlin.test.assertTrue(plan.commands.flatten().containsAll(listOf("cmake", "python@3.12")))
        kotlin.test.assertTrue(featureOptions("linux").none { it.extra.id == "wivrn-macos" })
    }
    @Test fun drawingOnPreparesOnlyTheMacReaderAndDoesNotInstallAnIpadApp() {
        val extra = extrasCatalog.single { it.id == "drawing-on" }
        assertEquals("drawing-on", extra.id)
        assertEquals("public/docs/drawing_on.md", extra.guide)
        assertEquals(setOf("xcrun"), extraTools(setOf(extra.id), "mac"))
        assertEquals(listOf(listOf("/bin/zsh", "native/field-drawingon/tools/prepare")),
            preparationCommands(setOf(extra.id), "mac"))
        for (platform in listOf("linux", "windows")) {
            assertTrue(preparationCommands(setOf(extra.id), platform).isEmpty())
            assertTrue(extraTools(setOf(extra.id), platform).isEmpty())
            assertFalse(featureOptions(platform, { true }, nvidia = false, rustErrors = emptyList(), solidcraftErrors = emptyList()).any { it.extra.id == extra.id })
        }
        val unavailable = featureOptions("mac", { it != "xcrun" }, nvidia = false,
            rustErrors = emptyList(), solidcraftErrors = emptyList()).single { it.extra.id == extra.id }
        assertFalse(unavailable.enabled)
        assertTrue("xcrun" in unavailable.missing)
        assertEquals("native/field-drawingon/.build/offline-review/drawingon-review",
            artifactCandidates(File("."), extra.id, "mac", emptyMap()).single().relativeTo(File(".")).path)
    }

}

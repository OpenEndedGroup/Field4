package afield.math.optimization.ceres

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A linked worktree that has not built the Ceres wrapper finds the primary checkout's copy, through
 * its `.git` file and `commondir`, the way `git worktree add` lays them out. A plain checkout, and a
 * worktree whose primary has no copy either, find nothing.
 */
class CeresLibraryLookupTest {
    private val relative = Path.of("build", "ken-ceres-redistributable", "libken_ceres_jvm.dylib")

    private fun layout(primaryHasLibrary: Boolean): Pair<Path, Path> {
        val root = Files.createTempDirectory("ceres-lookup-")
        val primary = root.resolve("field4").also { Files.createDirectories(it.resolve(".git/worktrees/topic")) }
        Files.writeString(primary.resolve(".git/worktrees/topic/commondir"), "../..\n")
        if (primaryHasLibrary) {
            Files.createDirectories(primary.resolve(relative).parent)
            Files.writeString(primary.resolve(relative), "not really a dylib")
        }
        val worktree = root.resolve("worktrees/topic").also { Files.createDirectories(it) }
        Files.writeString(worktree.resolve(".git"), "gitdir: ${primary.resolve(".git/worktrees/topic")}\n")
        return primary to worktree
    }

    @Test
    fun aWorktreeFindsThePrimaryCheckoutsLibrary() {
        val (primary, worktree) = layout(primaryHasLibrary = true)
        assertEquals(primary.resolve(relative).normalize(), CeresNativeLibrary.inPrimaryCheckout(worktree, relative))
    }

    @Test
    fun nothingWhenThePrimaryHasNoneOrThisIsThePrimary() {
        val (primary, worktree) = layout(primaryHasLibrary = false)
        assertNull(CeresNativeLibrary.inPrimaryCheckout(worktree, relative))
        // The primary checkout's .git is a directory, not a gitdir file.
        assertNull(CeresNativeLibrary.inPrimaryCheckout(primary, relative))
    }
}

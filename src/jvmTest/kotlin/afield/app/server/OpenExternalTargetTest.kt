package afield.app.server

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What `POST /api/open-external` accepts: web addresses and absolute paths, nothing else. */
class OpenExternalTargetTest {
    @Test
    fun webAddressesAreOpenedAsTheyAre() {
        assertEquals(ExternalOpenTarget.Web("http://127.0.0.1:51443/keyframer_examples/#look"), externalOpenTarget(" http://127.0.0.1:51443/keyframer_examples/#look "))
        assertEquals(ExternalOpenTarget.Web("https://example.com/a?b=c"), externalOpenTarget("https://example.com/a?b=c"))
    }

    @Test
    fun otherSchemesAndRelativePathsAreRefused() {
        assertNull(externalOpenTarget("javascript:alert(1)"))
        assertNull(externalOpenTarget("ftp://example.com/x"))
        assertNull(externalOpenTarget("tools/routines.py"))
        assertNull(externalOpenTarget("http://"))
        assertNull(externalOpenTarget(""))
    }

    @Test
    fun pathsResolveHomeFileUrlsAndLineSuffixes() {
        val dir = Files.createTempDirectory("open-external").toFile()
        try {
            val report = File(dir, "2026-12-05.md").apply { writeText("# report") }
            assertEquals(ExternalOpenTarget.Path(report), externalOpenTarget(report.path))
            assertEquals(ExternalOpenTarget.Path(report), externalOpenTarget("${report.path}:12"))
            assertEquals(ExternalOpenTarget.Path(report), externalOpenTarget("${report.path}:12:4"))
            assertEquals(ExternalOpenTarget.Path(report), externalOpenTarget(report.toURI().toString()))
            assertEquals(ExternalOpenTarget.Path(report), externalOpenTarget("~/${report.name}", home = dir.path))
            // A name that really ends in :digits is kept whole.
            val odd = File(dir, "odd:7").apply { writeText("") }
            assertEquals(ExternalOpenTarget.Path(odd), externalOpenTarget(odd.path))
        } finally {
            dir.deleteRecursively()
        }
    }
}

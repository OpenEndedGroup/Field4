package afield.data.table

import afield.app.server.SessionInformation
import afield.app.server.documents
import afield.app.server.thisSessionInfo
import afield.document.graph.Box
import afield.math.optimization.ceres.CeresNativeLibrary
import afield.math.optimization.ceres.FfmCeresBackend
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Constraint-solving sheets against the real formula engine and the real Ceres wrapper: `=free(...)`
 * variable cells, formulas that trace back to them, `eq` / `le` / `ge` assertions, the weak stay that
 * makes an underdetermined sheet move as little as it can, the edit that holds, and the infeasible
 * assertion reported in its cell. Design: dev_docs/SPREADSHEET_CONSTRAINTS.md.
 */
class SpreadsheetConstraintsTest {
    private lateinit var session: SessionInformation
    private lateinit var sheet: Box

    @BeforeTest
    fun setUp() {
        val root = Box("root")
        session = SessionInformation(filename = "<sheet-constraints-${System.nanoTime()}>", documentName = "sheetconstraints", root = root, ephemeral = true)
        root.inside = session
        session.loading = false
        thisSessionInfo.set(session)
        documents[session.filename] = session
        sheet = Box("sheet").also {
            it.inside = session
            session.boxes[it.id] = it
            session.root.children.add(it)
        }
        // The UI keeps a solver failure in the sheet's status instead of throwing. Without this
        // preflight a missing native library looks like nine unrelated arithmetic regressions.
        try {
            FfmCeresBackend()
        } catch (failure: Throwable) {
            throw AssertionError(
                "Spreadsheet constraint tests require a working Ceres library at ${CeresNativeLibrary.defaultPath}. " +
                    "Run ${CeresNativeLibrary.HOW_TO_BUILD} before this suite.",
                failure,
            )
        }
    }

    @AfterTest
    fun tearDown() {
        documents.remove(session.filename)
    }

    private fun value(ref: String): Double = sheet.getSpreadsheetCell(ref).d
    private fun snap() = sheet.getSpreadsheetSnapshot()
    private fun cell(ref: String) = assertNotNull(snap().cell(ref), "no cell $ref")
    private fun input(ref: String) = sheet.getSpreadsheetState().cell(ref)?.input
    private fun near(expected: Double, actual: Double, tol: Double = 1e-6, what: String = "") =
        assertTrue(abs(expected - actual) <= tol * (1 + abs(expected)), "$what expected $expected, was $actual")

    @Test
    fun anEqualityRunsBothWays() {
        sheet.editSpreadsheet(broadcast = false) {
            cell("A1", "Celsius"); formula("B1", "free(100)")
            cell("A2", "Fahrenheit"); formula("B2", "free(0)")
            formula("B3", "B2 eq B1 * 9.0 / 5.0 + 32.0")
        }
        // Nothing edited yet: both move, as little as they can, and the assertion holds.
        val c0 = value("B1"); val f0 = value("B2")
        near(f0, c0 * 1.8 + 32, what = "first solve")
        assertEquals("assertion", cell("B3").type)
        assertTrue(cell("B3").display.startsWith("✓"), cell("B3").display)
        assertEquals("variable", cell("B1").type)

        // Edit Celsius: it holds exactly and Fahrenheit follows.
        sheet.editSpreadsheet(broadcast = false) { formula("B1", "free(100)") }
        near(100.0, value("B1"), 1e-9, "edited C")
        near(212.0, value("B2"), 1e-7, "F from C")
        assertEquals("=free(212)", input("B2"))

        // Type a plain number over Fahrenheit: still a variable, and Celsius follows the other way.
        sheet.editSpreadsheet(broadcast = false) { cell("B2", 32) }
        assertEquals("=free(32)", input("B2"))
        near(0.0, value("B1"), 1e-7, "C from F")
        assertTrue(cell("B3").display.startsWith("✓"), cell("B3").display)
        assertNotNull(snap().solve, "header summary")
    }

    @Test
    fun anEditMovesTheOthersAsLittleAsItCan() {
        sheet.editSpreadsheet(broadcast = false) {
            formula("A1", "free(3)")
            formula("A2", "free(7)")
            formula("A3", "free(42)")
            formula("B1", "A1 + A2 eq 10")
            formula("B2", "A1 * 2 + A3")
        }
        near(3.0, value("A1")); near(7.0, value("A2")); near(42.0, value("A3"))
        near(48.0, value("B2"), what = "formula over variables")

        sheet.editSpreadsheet(broadcast = false) { formula("A1", "free(6)") }
        near(6.0, value("A1"), 1e-9, "edited")
        near(4.0, value("A2"), 1e-7, "moved by the equality")
        near(42.0, value("A3"), 1e-9, "untouched by anything stays put")
        near(54.0, value("B2"), what = "downstream formula recomputed")
    }

    @Test
    fun underdeterminedMovesBothByTheLeastSquareChange() {
        // w * h = 40 from w = 4, h = 5: the stay is equal on both, so both stretch, by the same
        // relative amount to first order (the minimal-norm change); neither stays fixed.
        sheet.editSpreadsheet(broadcast = false) {
            formula("A1", "free(4)")
            formula("A2", "free(5)")
            formula("A3", "A1 * A2")
            formula("A4", "A3 eq 40")
        }
        val w = value("A1"); val h = value("A2")
        near(40.0, w * h, 1e-7, "area")
        assertTrue(w > 4.0 && h > 5.0, "both moved: w=$w h=$h")
        // Lagrange: (w-4, h-5) parallel to the gradient (h, w).
        near((w - 4) / h, (h - 5) / w, 1e-4, "minimal change")
    }

    @Test
    fun theDocsRectangleStopsAnEditAtItsBound() {
        sheet.editSpreadsheet(broadcast = false) {
            formula("B1", "free(4)"); formula("B2", "free(5)"); formula("B3", "B1 * B2")
            formula("B5", "B3 eq 40"); formula("B6", "B1 le 6")
        }
        assertEquals("5.9488", cell("B1").display); assertEquals("6.7241", cell("B2").display)
        sheet.editSpreadsheet(broadcast = false) { cell("B1", 8) }
        near(6.0, value("B1"), 1e-9, "edit stopped at the bound")
        assertEquals("6.6667", cell("B2").display)
    }

    @Test
    fun inequalitiesBecomeBoundsOrBarriers() {
        sheet.editSpreadsheet(broadcast = false) {
            formula("A1", "free(5)")
            formula("A2", "free(5)")
            formula("B1", "A1 ge 7")          // a bound on one variable
            formula("B2", "A1 + A2 le 9")     // a barrier over two
            formula("B3", "0 le A2")          // number on the left
        }
        assertTrue(value("A1") >= 7.0 - 1e-7, "bound: ${value("A1")}")
        assertTrue(value("A1") + value("A2") <= 9.0 + 1e-6, "barrier: ${value("A1")} + ${value("A2")}")
        assertTrue(value("A2") >= -1e-7, "reversed bound: ${value("A2")}")
        listOf("B1", "B2", "B3").forEach { assertTrue(cell(it).display.startsWith("✓"), "$it ${cell(it).display}") }
    }

    @Test
    fun anEditIsRememberedInTheStoredSheet() {
        sheet.editSpreadsheet(broadcast = false) {
            formula("A1", "free(1)"); formula("A2", "free(2)"); formula("B1", "A1 + A2 eq 3")
        }
        snap()
        assertEquals(mapOf("0:0" to "=free(1)", "1:0" to "=free(2)"), sheet.getSpreadsheetState().solved)
        // A second document (a reopened Field) sees the edit through the stored record alone.
        documents.remove(session.filename)
        val reopened = SessionInformation(filename = "<sheet-constraints-reopen-${System.nanoTime()}>", documentName = "reopen", root = session.root, ephemeral = true)
        reopened.loading = false
        val copy = Box("sheet-copy").also { it.inside = reopened; reopened.boxes[it.id] = it }
        copy.setSpreadsheetState(sheet.getSpreadsheetState().let { st ->
            st.copy(cells = st.cells.map { if (it.row == 0 && it.col == 0) it.copy(input = "=free(10)") else it })
        }, broadcast = false)
        documents[reopened.filename] = reopened
        near(10.0, copy.getSpreadsheetCell("A1").d, 1e-9, "edit held")
        near(-7.0, copy.getSpreadsheetCell("A2").d, 1e-7, "other moved")
        documents.remove(reopened.filename)
        documents[session.filename] = session
    }

    @Test
    fun anEditYieldsToARequiredAssertion() {
        sheet.editSpreadsheet(broadcast = false) {
            formula("A1", "free(10)")
            formula("A2", "free(10)")
            formula("B1", "A1 le 50")           // a bound
            formula("B2", "A2 - A1 eq 5")        // an equality
            formula("B3", "A1 + A2 le 80")       // a barrier over two
        }
        // First solve, nothing edited: both meet the equality halfway, the minimal change.
        near(7.5, value("A1"), 1e-6); near(12.5, value("A2"), 1e-6)
        sheet.editSpreadsheet(broadcast = false) { formula("A1", "free(100)") }
        // The header describes the solve the edit triggered (a later recompute has nothing edited).
        val afterEdit = sheet.getSpreadsheetSnapshot(forceRecompute = false).solve
        assertTrue(afterEdit!!.contains("edit yielded"), afterEdit)
        // The bound stops A1 at 50, the equality takes A2 to 55, and then the barrier (105 > 80) pushes
        // the edited A1 back further, to the point where A1 + A1 + 5 = 80.
        near(37.5, value("A1"), 1e-6, "edit pushed back")
        near(42.5, value("A2"), 1e-6, "equality kept")
        listOf("B1", "B2", "B3").forEach { assertTrue(cell(it).display.startsWith("✓"), "$it ${cell(it).display}") }
    }

    @Test
    fun anInfeasibleAssertionIsReportedInItsCell() {
        sheet.editSpreadsheet(broadcast = false) {
            formula("A1", "free(6)")
            formula("B1", "A1 ge 10")
            formula("B2", "A1 le 5")
            formula("B3", "3 eq 4")
        }
        val violated = listOf("B1", "B2", "B3").filter { cell(it).display.startsWith("✗") }
        assertTrue("B3" in violated, "a constant falsehood is violated: ${cell("B3").display}")
        assertTrue(violated.size >= 2, "at least one of the contradictory pair is violated: " +
            listOf("B1", "B2").map { cell(it).display })
        assertTrue(cell("B1").htmlDisplay!!.contains("data-assertion"), cell("B1").htmlDisplay)
        assertTrue(snap().solve!!.contains("violated"), snap().solve)
        assertTrue(cell("B1").display.contains("off by"), cell("B1").display)
    }

    @Test
    fun sumKeepsTheTraceAndOtherBoxesReadNumbers() {
        sheet.editSpreadsheet(broadcast = false) {
            formula("A1", "free(30)")
            formula("A2", "free(30)")
            formula("A3", "free(30)")
            formula("A4", "sum(A1:A3) eq 120")
            formula("A5", "sqrt(A1 * A1) eq 40")
        }
        near(120.0, value("A1") + value("A2") + value("A3"), 1e-7, "budget")
        near(40.0, value("A1"), 1e-6, "through sqrt")
        assertTrue(sheet.getSpreadsheetCellValue("A1") is Double, "outside the sheet a variable is a number")
        // Existing numeric formulas still read as numbers.
        sheet.editSpreadsheet(broadcast = false) { formula("C1", "sum(2, 3).toInt()"); formula("C2", "sqrt(16.0) + 1") }
        assertEquals("5", cell("C1").display)
        assertEquals("5", cell("C2").display)
    }

    /**
     * A piano string by Mersenne's law, f = sqrt(T / μ) / 2L, with every cell in units and the
     * tension free: asking for A3 moves the tension in newtons. Before traced quantities, `| N` turned
     * the variable into a fixed number and `sqrt` dropped the units, so the frequency read in cm⁻¹ and
     * the sheet could not solve.
     */
    @Test
    fun aVariableWithUnitsSolvesThroughSqrt() {
        sheet.editSpreadsheet(broadcast = false) {
            formula("B1", "0.62 | m")
            formula("B2", "0.0071 | kg/m")
            formula("B3", "free(500)")
            formula("B4", "B3 | N")
            formula("B5", "(sqrt(B4 / B2) / (2 * B1)).to(Hz)")
            formula("B6", "B5 eq (220 | Hz)")
            formula("B7", "sqrt(B4 / B2)")
        }
        val expected = 220.0 * 220.0 * 4 * 0.62 * 0.62 * 0.0071
        near(expected, value("B3"), 1e-5, "tension")
        assertTrue(cell("B6").display.startsWith("✓"), cell("B6").display)
        assertTrue(cell("B5").display.endsWith("Hz"), cell("B5").display)
        assertTrue(cell("B4").display.endsWith(" N"), cell("B4").display)
        // m/s, as kotunil writes it, from sqrt of N / (kg/m).
        assertTrue(cell("B7").display.contains("m") && cell("B7").display.contains("s"), cell("B7").display)
        near(220.0, (sheet.getSpreadsheetCellValue("B5") as afield.math.units.Quantity).displayValue, 1e-5, "read from outside")
    }

    @Test
    fun assertionsCompareQuantitiesOfOneKindInSi() {
        sheet.editSpreadsheet(broadcast = false) {
            formula("A1", "free(3)")
            formula("A2", "A1 | cm")
            formula("A3", "A2 eq (0.05 | m)")
            formula("B1", "(100 | cm) eq (1 | m)")
            formula("C1", "free(2)")
            formula("C2", "(C1 | m) eq (3 | s)")
        }
        near(5.0, value("A1"), 1e-6, "5 cm is 0.05 m")
        assertTrue(cell("B1").display.startsWith("✓"), cell("B1").display)
        assertEquals("#ERR", cell("C2").display.take(4), cell("C2").display)
        assertTrue(cell("C2").errorDetail!!.contains("compares"), cell("C2").errorDetail)
    }

    @Test
    fun unitsSurviveSqrtPowAndAbsWithoutVariables() {
        sheet.editSpreadsheet(broadcast = false) {
            formula("A1", "sqrt((9 | m) * (4 | m))")
            formula("A2", "pow(3 | m, 2)")
            formula("A3", "abs(-2 | s)")
            formula("A4", "(1500 | m).to(km)")
        }
        val a1 = sheet.getSpreadsheetCellValue("A1") as afield.math.units.Quantity
        near(6.0, a1.value, what = "sqrt of 36 m²")
        assertEquals("m", a1.unitSymbols, "sqrt keeps the unit")
        val a2 = sheet.getSpreadsheetCellValue("A2") as afield.math.units.Quantity
        near(9.0, a2.value, what = "pow")
        assertTrue(cell("A3").display.endsWith("s"), cell("A3").display)
        assertEquals("1.5 km", cell("A4").display)
    }
}

package com.example.notesapp

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CloneDispositionAuditTest {
    // intent#SC-001
    // intent#SC-002
    @Test
    fun baselineReportInventoryAndFreshReportAreCoveredByDispositions() {
        val commonRoot = checkNotNull(System.getenv("HARNESS_COMMON_ROOT")) {
            "HARNESS_COMMON_ROOT must point to the common harness repository root"
        }
        val feature = File(commonRoot, ".scratch/2026-12-12-jscpd-refactor")
        val evidence = File(feature, "evidence")
        val baseline = JSONObject(File(evidence, "baseline-jscpd/android-jscpd-report.json").readText())
        val fresh = JSONObject(File(evidence, "final-jscpd/android-jscpd-report.json").readText())
        val baselineCount = baseline.getJSONArray("duplicates").length()
        val freshDuplicates = fresh.getJSONArray("duplicates")

        assertEquals("approved Android baseline pair inventory", 32, baselineCount)
        val freshCloneCount = fresh.getJSONObject("statistics").getJSONObject("total").getInt("clones")
        assertEquals("fresh report clone count matches its inventory", freshCloneCount, freshDuplicates.length())

        val ids = mutableSetOf<Int>()
        File(evidence, "clone-dispositions.md").readLines().forEach { line ->
            val cells = line.split('|').map(String::trim)
            if (cells.size < 5 || !cells[1].startsWith("android ")) return@forEach
            val pairId = cells[1].removePrefix("android ").toIntOrNull() ?: return@forEach
            assertFalse("duplicate Android disposition row for pair $pairId", ids.contains(pairId))
            assertTrueDisposition(pairId, cells[3])
            ids += pairId
        }

        assertEquals("every Android baseline pair has exactly one disposition", (1..baselineCount).toSet(), ids)

        val freshRows = File(evidence, "clone-dispositions.md").readLines().freshDispositionRows("Android")
        assertEquals("every fresh Android report row has a disposition", freshCloneCount, freshRows.size)
        freshRows.forEachIndexed { index, row ->
            assertEquals("fresh Android disposition rows are sequential", index + 1, row.first)
            require(row.second.isNotBlank()) { "fresh Android pair ${row.first} is missing its disposition" }
        }
    }

    private fun List<String>.freshDispositionRows(platform: String): List<Pair<Int, String>> {
        val header = indexOfFirst { it.startsWith("### $platform — ") }
        require(header >= 0) { "missing fresh $platform disposition section" }
        return drop(header + 1).takeWhile { !it.startsWith("### ") }.mapNotNull { line ->
            val cells = line.split('|').map(String::trim)
            if (cells.size < 4) return@mapNotNull null
            val pair = cells[1].toIntOrNull() ?: return@mapNotNull null
            pair to cells[3]
        }
    }

    private fun assertTrueDisposition(pairId: Int, cell: String) {
        require(cell.startsWith("Verified — ") && cell.removePrefix("Verified — ").isNotBlank()) {
            "Android pair $pairId has no verified disposition and reason: $cell"
        }
    }
}

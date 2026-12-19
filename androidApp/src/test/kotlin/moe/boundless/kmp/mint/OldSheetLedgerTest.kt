package moe.boundless.kmp.mint

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Every screen that still opens an old sheet: the Android Panel or Material sheet, or a SwiftUI sheet on the iPhone. Each is listed in
 * docs/mint-sheet-ledger.txt until it moves to a Mint sheet. A new old sheet fails, and so does a line whose screen has moved, so the
 * ledger is always the to do list. LEDGER_WRITE=1 rewrites the ledger from the code.
 */
class OldSheetLedgerTest {
    private val root: File =
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }

    private val ledger = File(root, "docs/mint-sheet-ledger.txt")

    private fun scan(
        dir: String,
        ext: String,
        old: Regex,
        skip: Set<String>,
    ): Set<String> =
        File(root, dir)
            .walkTopDown()
            .filter { it.isFile && it.extension == ext }
            .map { it.relativeTo(root).path }
            .filter { path -> path !in skip && old.containsMatchIn(File(root, path).readText()) }
            .toSortedSet()

    private fun found(): Set<String> =
        scan(
            "androidApp/src/main/kotlin",
            "kt",
            Regex("""\b(PanelSheet|ModalBottomSheet)\("""),
            emptySet(),
        ) +
            listOf("apple/Shared/Sources", "apple/iOS").flatMap {
                scan(
                    it,
                    "swift",
                    Regex("""\.(sheet|fullScreenCover|panelSheet)\("""),
                    setOf("apple/Shared/Sources/DesignSystem/Panel/PanelSheet.swift"),
                )
            }

    private fun listed(): Set<String> =
        if (!ledger.isFile) {
            emptySet()
        } else {
            ledger
                .readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .toSet()
        }

    @Test
    fun `every screen with an old sheet is in the ledger and every ledger line still has one`() {
        val found = found()
        if (System.getenv("LEDGER_WRITE") == "1") {
            ledger.writeText(HEADER + found.sorted().joinToString("\n", postfix = "\n"))
            return
        }
        val listed = listed()
        val added = found - listed
        val moved = listed - found
        assertTrue(
            added.isEmpty() && moved.isEmpty(),
            buildString {
                if (added.isNotEmpty()) append("Old sheets not in the ledger (use a Mint sheet):\n  ${added.joinToString("\n  ")}\n")
                if (moved.isNotEmpty()) append("On Mint now, take these out of the ledger:\n  ${moved.joinToString("\n  ")}\n")
            },
        )
    }

    private companion object {
        const val HEADER =
            "# Screens that still open an old sheet: Android PanelSheet or ModalBottomSheet, iPhone SwiftUI .sheet,\n" +
                "# .fullScreenCover or .panelSheet. Move each to a Mint sheet, then delete its line. OldSheetLedgerTest keeps this true.\n"
    }
}

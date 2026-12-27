// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases the web page answers too (`scripts/check-track-row.mjs`): one name, one title, one label. */
class TrackNameCasesTest {
    @Test fun `every shared case`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "docs/rules").isDirectory }
        val cases = File(root, "docs/rules/track-name-cases.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertTrue("the file holds cases", cases.size > 5)
        for (case in cases) {
            val (file, called, label) = case.split('\t')
            assertEquals(file, called, SupportedFormats.titleFrom(file))
            assertEquals(file, label, SupportedFormats.labelFor(file))
        }
    }
}

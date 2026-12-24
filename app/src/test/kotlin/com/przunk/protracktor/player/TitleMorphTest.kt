// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.player

import org.junit.Assert.*
import org.junit.Test

/** B80: a file name breaks into signs and the title settles out of them, from the left. */
class TitleMorphTest {
    private val from = "elysium.mod"
    private val to = "Elysium (remix)"
    private fun at(progress: Float) = TitleMorph.frame(from, to, progress)
    private val moments = (0..100).map { it / 100f }

    @Test fun `it starts as the file name and ends as the title`() {
        assertEquals(from.length, at(0f).text.length)
        // One sign or two may have gone already; the name is still there to be read.
        assertTrue(at(0f).text.indices.count { at(0f).text[it] == from[it] } >= from.length - 2)
        assertEquals(TitleMorph.Frame(to, to.length), at(1f))
    }

    @Test fun `what has settled is the title's, never less than before, and stands still`() {
        var before = 0
        for (moment in moments) {
            val frame = at(moment)
            assertTrue("$moment", frame.settled >= before)
            assertEquals(to.take(frame.settled), frame.text.take(frame.settled))
            before = frame.settled
        }
        assertEquals("nothing of the title while the name is breaking", 0, at(.2f).settled)
        assertTrue("letters come one by one", moments.map { at(it).settled }.distinct().size > to.length - 2)
    }

    @Test fun `the signs change, and not all at once`() {
        val one = at(.3f).text; val next = at(.34f).text
        val changed = (4 until minOf(one.length, next.length)).count { one[it] != next[it] }
        assertTrue("$one $next", changed in 1 until minOf(one.length, next.length) - 4)
        assertTrue(at(.3f).text.drop(at(.3f).settled).all { it == ' ' || it in TitleMorph.SIGNS })
    }

    /** B85: a list of ten morphs at once. */
    @Test fun `two rows at the same moment do not show the same signs`() {
        for (moment in listOf(.25f, .3f, .35f, .4f)) {
            val rows = listOf("01 - title.spc" to "Wwwwwwwwwwwwww", "02 - story.spc" to "Mmmmmmmmmmmmmm").map { (name, title) -> TitleMorph.frame(name, title, moment) }
            val from = rows.maxOf { it.settled }
            val alike = (from until 14).count { rows[0].text[it] == rows[1].text[it] }
            assertTrue("$moment $rows", alike <= (14 - from) / 3)
        }
        assertEquals("the dock and the list show one tune alike", TitleMorph.frame(from, to, .4f), TitleMorph.frame(from, to, .4f))
    }

    @Test fun `the length runs from one to the other, for a shorter title too`() {
        val shorter = moments.map { TitleMorph.frame("a_very_long_file_name.mod", "Hi", it).text.length }
        assertEquals(25, shorter.first()); assertEquals(2, shorter.last())
        assertEquals(shorter.sortedDescending(), shorter)
        assertEquals(moments.map { at(it).text.length }.sorted(), moments.map { at(it).text.length })
    }

    @Test fun `a character of two halves is never cut, and odd titles do not break it`() {
        val music = "A\uD83C\uDFB5B"
        for (moment in moments) {
            val frame = TitleMorph.frame("x.mod", music, moment)
            assertFalse(frame.settled > 0 && Character.isHighSurrogate(frame.text[frame.settled - 1]))
            TitleMorph.frame("", "T", moment); TitleMorph.frame("name", "", moment)
        }
    }

    @Test fun `only the tune just learned, and only for a while`() {
        val learned = JustLearned("a", 1_000)
        assertTrue(learned.covers("a", 1_500))
        assertFalse(learned.covers("b", 1_500))
        assertFalse(learned.covers(null, 1_500))
        assertFalse(learned.covers("a", 1_001 + JustLearned.FRESH_MILLIS))
    }

    /** B85: a list learns several at once, and more while the first still morph. */
    @Test fun `titles learned one after another do not stop each other`() {
        val both = JustLearned.adding(JustLearned("a", 1_000), listOf("b", "c"), 1_400)!!
        assertEquals(listOf(true, true, true), listOf("a", "b", "c").map { both.covers(it, 1_500) })
        assertEquals("each for its own while", listOf(false, true), listOf("a", "b").map { both.covers(it, 1_001 + JustLearned.FRESH_MILLIS) })
        val later = JustLearned.adding(both, listOf("d"), 1_200 + JustLearned.FRESH_MILLIS)!!
        assertEquals("one that is over is let go", setOf("b", "c", "d"), later.at.keys)
        assertEquals("nothing new changes nothing", both, JustLearned.adding(both, emptyList(), 9_000))
        assertEquals(null, JustLearned.adding(null, emptyList(), 9_000))
        assertEquals("learned again morphs again", 5_000L, JustLearned.adding(both, listOf("b"), 5_000)!!.at["b"])
    }
}

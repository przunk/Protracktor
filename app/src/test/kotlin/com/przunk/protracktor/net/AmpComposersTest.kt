// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.net

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * B70: AMP's composers by AMP's ids, read from the daily map, and the modules it says play with
 * VBlank timing. The shapes are the map's own, as of 2026-11-22; the people and modules are made up where a case needs it.
 */
@RunWith(RobolectricTestRunner::class)
class AmpComposersTest {
    @get:Rule val folder = TemporaryFolder()

    private fun module(id: Long, path: String, authors: String, timing: String = "null") =
        """{"module_id":$id,"title":"x","authors":$authors,"file_name":"${path.substringAfterLast('/')}",""" +
            """"file_size":42,"replay_timing":$timing,"path":"$path"}"""
    private fun person(id: Long, name: String) = """{"id":$id,"name":"$name"}"""
    private fun map(vararg modules: String) =
        """{"generated_at":"2026-11-22T23:59:31Z","modules":[${modules.joinToString(",")}]}""".toByteArray()
    private fun authorsOf(vararg modules: String) = Amp.parseIndex(map(*modules)).associate { it.title to it.author }

    @Test fun `a composer is AMP's name, wherever the module is filed, and co-authors go together`() {
        val got = authorsOf(
            module(1, "S/Superbee/MOD.komeplipop.gz", "[${person(500, "Superbee")},${person(501, "Monty")}]"),
            module(2, "M/Monty/MOD.vin'dieu.gz", "[${person(501, "Monty")}]"),
            // filed under someone else's folder: the composer still decides
            module(3, "S/Superbee/MOD.by-monty.gz", "[${person(501, "Monty")}]"),
            // the same pair listed the other way round is the same group
            module(4, "M/Monty/MOD.komeplipop-5.0.gz", "[${person(501, "Monty")},${person(500, "Superbee")}]"),
        )
        assertEquals("Monty & Superbee", got["MOD.komeplipop"])
        assertEquals("Monty & Superbee", got["MOD.komeplipop-5.0"])
        assertEquals("Monty", got["MOD.vin'dieu"])
        assertEquals("Monty", got["MOD.by-monty"])
    }

    @Test fun `two people with one name stay two, told apart by AMP's own folder`() {
        val got = authorsOf(
            module(1, "P/Powerslave(UK)/MOD.uk-one.gz", "[${person(5886, "Powerslave")}]"),
            module(2, "P/Powerslave(UK)/MOD.uk-two.gz", "[${person(5886, "Powerslave")}]"),
            module(3, "P/Powerslave(S)/MOD.se-one.gz", "[${person(9043, "Powerslave")}]"),
        )
        assertEquals("Powerslave(UK)", got["MOD.uk-one"])
        assertEquals("Powerslave(UK)", got["MOD.uk-two"])
        assertEquals("Powerslave(S)", got["MOD.se-one"])
    }

    @Test fun `where no folder tells them apart, AMP's id does`() {
        val got = authorsOf(
            module(1, "A/Ale/MOD.first.gz", "[${person(149, "Ale")}]"),
            module(2, "A/Ale/MOD.second.gz", "[${person(150, "Ale")}]"),
            module(3, "A/Ale/MOD.third.gz", "[${person(151, "Ale")}]"),
        )
        assertEquals(setOf("Ale (AMP 149)", "Ale (AMP 150)", "Ale (AMP 151)"), got.values.toSet())
    }

    @Test fun `of two namesakes, the one without a folder of their own keeps the bare name`() {
        val got = authorsOf(
            module(1, "M/Mark(NL)/MOD.dutch.gz", "[${person(4595, "Mark")}]"),
            module(2, "M/Mark/MOD.plain.gz", "[${person(4596, "Mark")}]"),
        )
        assertEquals("Mark(NL)", got["MOD.dutch"])
        assertEquals("Mark", got["MOD.plain"])
    }

    /** [counts] modules of one namesake each, all in one folder, so that no folder tells them apart. */
    private fun namesakes(vararg counts: Pair<Long, Int>): Map<Long, String> {
        var n = 0L
        val by = HashMap<String, Long>()
        val modules = counts.flatMap { (id, count) ->
            (1..count).map { k ->
                by["MOD.$id-$k"] = id
                module(++n, "B/Brainiac/MOD.$id-$k.gz", "[${person(id, "Brainiac")}]")
            }
        }
        return authorsOf(*modules.toTypedArray()).entries.associate { by.getValue(it.key) to it.value }
    }

    @Test fun `of namesakes no folder tells apart, a clear majority keeps the bare name`() {
        assertEquals(mapOf(789L to "Brainiac", 790L to "Brainiac (AMP 790)"), namesakes(789L to 13, 790L to 4))
        assertEquals(mapOf(1L to "Brainiac (AMP 1)", 2L to "Brainiac", 3L to "Brainiac (AMP 3)"),
            namesakes(1L to 2, 2L to 7, 3L to 1))
    }

    @Test fun `three times as many is not yet a clear majority`() {
        assertEquals(mapOf(789L to "Brainiac (AMP 789)", 790L to "Brainiac (AMP 790)"), namesakes(789L to 12, 790L to 4))
    }

    @Test fun `co-authored modules count for each of their authors`() {
        // Alone it is 4 against 1, a majority; the two co-authored ones make it 4 against 3.
        val got = authorsOf(
            *(1L..4L).map { module(it, "B/Brainiac/MOD.one-$it.gz", "[${person(789, "Brainiac")}]") }.toTypedArray(),
            module(5, "B/Brainiac/MOD.two.gz", "[${person(790, "Brainiac")}]"),
            module(6, "S/Sonet/MOD.both-1.gz", "[${person(790, "Brainiac")},${person(9, "Sonet")}]"),
            module(7, "S/Sonet/MOD.both-2.gz", "[${person(790, "Brainiac")},${person(9, "Sonet")}]"),
        )
        assertEquals("Brainiac (AMP 789)", got["MOD.one-1"])
        assertEquals("Brainiac (AMP 790)", got["MOD.two"])
        assertEquals("Brainiac (AMP 790) & Sonet", got["MOD.both-1"])
    }

    @Test fun `a majority's bare name that is someone's folder label stays theirs, the folder's gives way`() {
        val got = authorsOf(
            module(1, "A/Axis(PL)/MOD.folder.gz", "[${person(449, "Axis")}]"),
            module(2, "A/Axis(F)/MOD.other.gz", "[${person(448, "Axis")}]"),
            *(3L..7L).map { module(it, "X/Same/MOD.real-$it.gz", "[${person(7000, "Axis(PL)")}]") }.toTypedArray(),
            module(8, "X/Same/MOD.second.gz", "[${person(7001, "Axis(PL)")}]"),
        )
        assertEquals("Axis (AMP 449)", got["MOD.folder"])
        assertEquals("Axis(PL)", got["MOD.real-3"])
        assertEquals("Axis(PL) (AMP 7001)", got["MOD.second"])
    }

    @Test fun `a folder label that is someone else's real name gives way to the id`() {
        val got = authorsOf(
            module(1, "A/Axis(PL)/MOD.one.gz", "[${person(449, "Axis")}]"),
            module(2, "A/Axis(F)/MOD.two.gz", "[${person(448, "Axis")}]"),
            module(3, "A/Axis(PL)/MOD.three.gz", "[${person(7000, "Axis(PL)")}]"),
        )
        assertEquals("Axis (AMP 449)", got["MOD.one"])
        assertEquals("Axis(F)", got["MOD.two"])
        assertEquals("Axis(PL)", got["MOD.three"])
    }

    @Test fun `a map without composers, or with the old list of names, keeps the folder`() {
        val got = authorsOf(
            module(1, "N/Nork/MOD.none.gz", "null"),
            module(2, "N/Nork/MOD.empty.gz", "[]"),
            module(3, "N/Nork/MOD.names.gz", """["Nork","Someone"]"""),
        )
        assertEquals(setOf("Nork"), got.values.toSet())
    }

    @Test fun `AMP's VBL marks a module for VBlank timing, CIA and null do not`() {
        val parsed = Amp.parseIndex(map(
            module(1, "S/Superbee/MOD.komeplipop.gz", "[${person(500, "Superbee")}]", "\"VBL\""),
            module(2, "M/Monty/MOD.komeplipop-5.0.gz", "[${person(501, "Monty")}]", "\"CIA\""),
            module(3, "M/Monty/MOD.unmeasured.gz", "[${person(501, "Monty")}]"),
        )).associate { it.title to it.vblank }
        assertEquals(mapOf("MOD.komeplipop" to true, "MOD.komeplipop-5.0" to false, "MOD.unmeasured" to false), parsed)
    }

    @Test fun `the VBlank list answers what was written, and a rewrite replaces it`() {
        val list = AmpVblank(File(folder.root, "amp-vblank.txt"))
        assertFalse(list.has("S/Superbee/MOD.komeplipop.gz")) // no file yet: CIA
        assertTrue(list.write(listOf("S/Superbee/MOD.komeplipop.gz", "M/Monty/MOD.maneges.gz")))
        assertTrue(list.has("S/Superbee/MOD.komeplipop.gz"))
        assertTrue(list.has("M/Monty/MOD.maneges.gz"))
        assertFalse(list.has("M/Monty/MOD.komeplipop-5.0.gz"))
        assertTrue(list.write(emptyList()))
        assertFalse(list.has("S/Superbee/MOD.komeplipop.gz"))
    }
}

// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import com.przunk.protracktor.Appearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** B72: left and right volume, stored as the engine takes it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class BalancePreferencesTest {
    private val context = RuntimeEnvironment.getApplication()
    private val preferences get() = context.getSharedPreferences("protracktor_preferences", Context.MODE_PRIVATE)

    @Before fun reset() { preferences.edit().remove("balance").commit() }

    @Test fun `never set is the centre, and asking writes nothing`() {
        assertEquals(0, Appearance.balance(context))
        assertFalse(preferences.contains("balance"))
    }

    @Test fun `a value is kept, on a step and in range, and a new reader recovers it`() {
        for ((asked, kept) in listOf(30 to 30, -45 to -45, 33 to 35, 31 to 30, 140 to 100, -140 to -100, 0 to 0)) {
            Appearance.selectBalance(context, asked)
            assertEquals("$asked", kept, Appearance.balance(ContextWrapper(context)))
        }
        assertFalse("the same value again is no change", Appearance.selectBalance(context, 0))
        assertTrue(Appearance.selectBalance(context, 5))
    }

    @Test fun `a stored value out of range or between steps is read as the engine would take it`() {
        preferences.edit().putInt("balance", 999).commit()
        assertEquals(100, Appearance.balance(context))
        preferences.edit().putInt("balance", -12).commit()
        assertEquals(-10, Appearance.balance(context))
    }
}

package com.tranchihieu.offlinesing.core.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeModeTest {

    @Test
    fun everyModeIsReadBackFromItsName() {
        ThemeMode.entries.forEach { assertEquals(it, ThemeMode.of(it.name)) }
    }

    @Test
    fun aMissingOrUnknownNameFollowsTheSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.of(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.of("SEPIA"))
    }
}

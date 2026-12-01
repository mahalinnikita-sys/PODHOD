package ru.podhod.app.feature.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressFormattingTest {
    @Test
    fun gramRepetitionsArePresentedAsKilogramRepetitions() {
        assertEquals(176f, volumeKilogramRepetitions(176_000), 0f)
        assertEquals("176", formatVolume(176_000))
        assertEquals("0", formatVolume(0))
    }
}

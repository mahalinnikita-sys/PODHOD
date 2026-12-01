package ru.podhod.app.core.timer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestSignalTest {
    @Test fun waveformsHaveFiniteDistinctPatternsAndLevels() {
        val soft = RestVibrationIntensity.SOFT
        val normal = RestVibrationIntensity.NORMAL
        val strong = RestVibrationIntensity.STRONG
        assertArrayEquals(longArrayOf(0, 160, 150, 160), soft.timings())
        assertArrayEquals(longArrayOf(0, 350, 200, 350, 200, 350), normal.timings())
        assertArrayEquals(longArrayOf(0, 700, 250, 700, 250, 700, 250, 700, 250, 700), strong.timings())
        assertTrue(soft.amplitudes()[1] < normal.amplitudes()[1])
        assertTrue(normal.amplitudes()[1] < strong.amplitudes()[1])
        assertTrue(strong.timings().sum() <= RestSignalPlayer.MAX_PLAYBACK_MS)
    }

    @Test fun modesChooseExactlyTheRequestedOutputs() {
        assertTrue(RestSignalMode.VIBRATION.vibration)
        assertFalse(RestSignalMode.VIBRATION.sound)
        assertTrue(RestSignalMode.BOTH.vibration && RestSignalMode.BOTH.sound)
        assertTrue(RestSignalMode.SOUND.sound)
        assertFalse(RestSignalMode.SOUND.vibration)
        assertFalse(RestSignalMode.OFF.sound || RestSignalMode.OFF.vibration)
    }

    @Test fun lockingMidPulseContinuesWithoutReplayingElapsedVibration() {
        val intensity = RestVibrationIntensity.NORMAL
        val pattern = RestVibrationWaveform(intensity.timings(), intensity.amplitudes())
        val remaining = checkNotNull(pattern.remainingAfter(650))
        assertArrayEquals(longArrayOf(0, 250, 200, 350), remaining.timings)
        assertArrayEquals(intArrayOf(0, 175, 0, 175), remaining.amplitudes)
    }

    @Test fun lockingBetweenPulsesPreservesTheRemainingGap() {
        val intensity = RestVibrationIntensity.SOFT
        val pattern = RestVibrationWaveform(intensity.timings(), intensity.amplitudes())
        val remaining = checkNotNull(pattern.remainingAfter(210))
        assertArrayEquals(longArrayOf(100, 160), remaining.timings)
        assertArrayEquals(intArrayOf(0, 90), remaining.amplitudes)
    }

    @Test fun repeatedTransitionsCannotExtendAnyIntensityPastItsOriginalDeadline() {
        RestVibrationIntensity.entries.forEach { intensity ->
            val pattern = RestVibrationWaveform(intensity.timings(), intensity.amplitudes())
            val deadline = intensity.timings().sum()
            for (elapsed in 0L until deadline) {
                val tail = checkNotNull(pattern.remainingAfter(elapsed))
                assertEquals(deadline - elapsed, tail.timings.sum())
                assertEquals(tail.timings.size, tail.amplitudes.size)
                assertEquals(0, tail.amplitudes[0])
            }
            assertNull(pattern.remainingAfter(deadline))
            assertNull(pattern.remainingAfter(deadline + 50))
        }
    }

    @Test fun lateScreenOffCanRecoverAfterTheInteractiveFlagChanges() {
        val screen = RestSignalScreen(initiallyInteractive = true)
        assertTrue(screen.sample(false))
        assertFalse(screen.sample(false))
        assertTrue(screen.screenOffBroadcast())
        assertFalse(screen.screenOffBroadcast())
    }

    @Test fun initiallyLockedPlaybackIgnoresStaleScreenOffAndWakeDoesNotRestartIt() {
        val screen = RestSignalScreen(initiallyInteractive = false)
        assertFalse(screen.sample(false))
        assertFalse(screen.screenOffBroadcast())
        assertFalse(screen.sample(true))
        assertTrue(screen.screenOffBroadcast())
        assertFalse(screen.sample(false))
    }

    @Test fun oldBackupsKeepTheirVibrationChoice() {
        assertEquals(RestSignalMode.VIBRATION, RestSignalMode.fromStorage(null, true))
        assertEquals(RestSignalMode.OFF, RestSignalMode.fromStorage(null, false))
        assertEquals(RestSignalMode.SOUND, RestSignalMode.fromStorage("SOUND", false))
        assertEquals(RestVibrationIntensity.NORMAL, RestVibrationIntensity.fromStorage(null))
    }
}

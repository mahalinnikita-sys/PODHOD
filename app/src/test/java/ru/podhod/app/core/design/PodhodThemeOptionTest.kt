package ru.podhod.app.core.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class PodhodThemeOptionTest {
    @Test
    fun missingOrUnknownStoredThemeFallsBackToLocker() {
        assertEquals(PodhodThemeOption.LOCKER, PodhodThemeOption.fromStorageKey(null))
        assertEquals(PodhodThemeOption.LOCKER, PodhodThemeOption.fromStorageKey("unknown-theme"))
    }

    @Test
    fun eachThemeRoundTripsThroughItsStableStorageKey() {
        PodhodThemeOption.entries.forEach { theme ->
            assertEquals(theme, PodhodThemeOption.fromStorageKey(theme.storageKey))
        }
    }

    @Test
    fun existingStorageKeysRemainCompatibleAndThemeKeysAreUnique() {
        assertEquals("quiet_forest", PodhodThemeOption.QUIET_FOREST.storageKey)
        assertEquals("graphite", PodhodThemeOption.GRAPHITE.storageKey)
        assertEquals("warm_light", PodhodThemeOption.WARM_LIGHT.storageKey)
        assertEquals("locker", PodhodThemeOption.LOCKER.storageKey)
        assertEquals(
            PodhodThemeOption.entries.size,
            PodhodThemeOption.entries.map { it.storageKey }.distinct().size,
        )
    }

    @Test
    fun onlyLightPalettesUseLightSystemBars() {
        assertEquals(
            setOf(
                PodhodThemeOption.WARM_LIGHT,
                PodhodThemeOption.CAPPUCCINO,
                PodhodThemeOption.LAVENDER_MIST,
            ),
            PodhodThemeOption.entries.filter { it.isLight }.toSet(),
        )
    }

    @Test
    fun everyPaletteMeetsTextAndControlContrastThresholds() {
        PodhodThemeOption.entries.forEach { option ->
            val palette = option.palette()
            val surfaces = listOf(
                "background" to palette.background,
                "surface" to palette.surface,
                "surfaceVariant" to palette.surfaceVariant,
            )
            surfaces.forEach { (name, background) ->
                assertContrast(option, "text/$name", palette.text, background, minimum = 4.5)
                assertContrast(option, "secondaryText/$name", palette.secondaryText, background, minimum = 4.5)
            }

            assertContrast(option, "onAccent/accent", palette.onAccent, palette.accent, minimum = 4.5)
            assertContrast(option, "onError/error", palette.onError, palette.error, minimum = 4.5)
            assertContrast(
                option,
                "onErrorContainer/errorContainer",
                palette.onErrorContainer,
                palette.errorContainer,
                minimum = 4.5,
            )
            assertContrast(option, "accent/background", palette.accent, palette.background, minimum = 3.0)
            assertContrast(option, "accent/surface", palette.accent, palette.surface, minimum = 3.0)
            assertContrast(option, "divider/background", palette.divider, palette.background, minimum = 3.0)
            assertContrast(option, "divider/surface", palette.divider, palette.surface, minimum = 3.0)
        }
    }

    @Test
    fun setKindLabelsOutlineAndCheckAreReadableInEveryPalette() {
        PodhodThemeOption.entries.forEach { option ->
            val palette = option.palette()
            assertContrast(option, "selected label", palette.text, palette.surfaceHigh, minimum = 4.5)
            assertContrast(option, "unselected label", palette.secondaryText, palette.surfaceLow, minimum = 4.5)
            assertContrast(option, "selected check and outline", palette.accent, palette.surfaceHigh, minimum = 3.0)
        }
    }

    private fun assertContrast(
        option: PodhodThemeOption,
        role: String,
        foreground: androidx.compose.ui.graphics.Color,
        background: androidx.compose.ui.graphics.Color,
        minimum: Double,
    ) {
        val contrast = contrastRatio(foreground, background)
        assertTrue(
            "${option.name} $role contrast is ${"%.2f".format(contrast)}:1; expected at least $minimum:1",
            contrast >= minimum,
        )
    }

    private fun contrastRatio(
        first: androidx.compose.ui.graphics.Color,
        second: androidx.compose.ui.graphics.Color,
    ): Double {
        val firstLuminance = luminance(first)
        val secondLuminance = luminance(second)
        val lighter = maxOf(firstLuminance, secondLuminance)
        val darker = minOf(firstLuminance, secondLuminance)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun luminance(color: androidx.compose.ui.graphics.Color): Double {
        fun linear(channel: Float): Double {
            val value = channel.toDouble()
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }

        return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
    }
}

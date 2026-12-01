package ru.podhod.app.core.copy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CopyToneTest {
    @Test
    fun everyDocumentedEventHasALocalMessageForEveryTone() {
        CopyTone.entries.forEach { tone ->
            CopyEvent.entries.forEach { event ->
                assertTrue(EmotionMessageCatalog.message(event, tone).isNotBlank())
            }
        }
    }

    @Test
    fun frequentEventsHaveFourUniqueVariantsForEachTone() {
        listOf(CopyEvent.WELCOME, CopyEvent.WORKOUT_START, CopyEvent.SET_RECORDED).forEach { event ->
            CopyTone.entries.forEach { tone ->
                val options = EmotionMessageCatalog.options(event, tone)
                assertEquals(4, options.size)
                assertEquals(4, options.toSet().size)
            }
        }
    }

    @Test
    fun friendlyIsTheFallbackAndFizrukCopyIsDistinctAndOriginal() {
        assertEquals(CopyTone.FRIENDLY, CopyTone.fromStorageKey(null))
        assertEquals(CopyTone.FRIENDLY, CopyTone.fromStorageKey("unknown"))
        assertNotEquals(
            EmotionMessageCatalog.message(CopyEvent.WELCOME, CopyTone.FRIENDLY),
            EmotionMessageCatalog.message(CopyEvent.WELCOME, CopyTone.FIZRUK),
        )
    }

    @Test
    fun frequencyNeverSuppressesFunctionalSaveFeedbackAndRareFiltersRoutineEvents() {
        assertFalse(EmotionMessageCatalog.isShown(CopyEvent.WELCOME, MessageFrequency.OFF))
        assertTrue(EmotionMessageCatalog.isShown(CopyEvent.WELCOME, MessageFrequency.RARE))
        assertFalse(EmotionMessageCatalog.isShown(CopyEvent.WORKOUT_START, MessageFrequency.RARE))
        assertFalse(EmotionMessageCatalog.isShown(CopyEvent.SET_RECORDED, MessageFrequency.USUAL))
        assertTrue(EmotionMessageCatalog.isShown(CopyEvent.SET_RECORDED, MessageFrequency.OFTEN))
    }

    @Test
    fun welcomeFrequencyIsAtMostDailyOrWeekly() {
        val today = LocalDate.of(2026, 11, 23)
        assertTrue(EmotionFrequencyPolicy.shouldShowWelcome(null, today, MessageFrequency.USUAL))
        assertFalse(EmotionFrequencyPolicy.shouldShowWelcome(today.toEpochDay(), today, MessageFrequency.USUAL))
        assertTrue(EmotionFrequencyPolicy.shouldShowWelcome(today.minusDays(1).toEpochDay(), today, MessageFrequency.USUAL))
        assertFalse(EmotionFrequencyPolicy.shouldShowWelcome(today.minusDays(6).toEpochDay(), today, MessageFrequency.RARE))
        assertTrue(EmotionFrequencyPolicy.shouldShowWelcome(today.minusDays(7).toEpochDay(), today, MessageFrequency.RARE))
        assertFalse(EmotionFrequencyPolicy.shouldShowWelcome(null, today, MessageFrequency.OFF))
    }
}

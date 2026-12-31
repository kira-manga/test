package com.ukkera.pos.types

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Wave16BackgroundGracePreferenceTest {

    @Test
    fun presetIdsDurationsAndFallbackDefaultsAreExact() {
        assertEquals(BackgroundGracePreset.FIFTEEN_MINUTES, BackgroundGracePreset.DEFAULT)
        assertEquals("5m", BackgroundGracePreset.FIVE_MINUTES.id)
        assertEquals(5L * 60_000L, BackgroundGracePreset.FIVE_MINUTES.durationMillis)
        assertEquals("15m", BackgroundGracePreset.FIFTEEN_MINUTES.id)
        assertEquals(15L * 60_000L, BackgroundGracePreset.FIFTEEN_MINUTES.durationMillis)
        assertEquals("30m", BackgroundGracePreset.THIRTY_MINUTES.id)
        assertEquals(30L * 60_000L, BackgroundGracePreset.THIRTY_MINUTES.durationMillis)
        assertEquals("60m", BackgroundGracePreset.ONE_HOUR.id)
        assertEquals(60L * 60_000L, BackgroundGracePreset.ONE_HOUR.durationMillis)
        assertEquals("240m", BackgroundGracePreset.FOUR_HOURS.id)
        assertEquals(240L * 60_000L, BackgroundGracePreset.FOUR_HOURS.durationMillis)

        for (preset in BackgroundGracePreset.entries) {
            assertEquals(preset, BackgroundGracePreset.fromIdOrDefault(preset.id))
        }
        assertEquals(BackgroundGracePreset.DEFAULT, BackgroundGracePreset.fromIdOrDefault(null))
        assertEquals(BackgroundGracePreset.DEFAULT, BackgroundGracePreset.fromIdOrDefault(""))
        assertEquals(BackgroundGracePreset.DEFAULT, BackgroundGracePreset.fromIdOrDefault("unknown"))
    }

    @Test
    fun storePersistsPresetNotifiesListenersAndReloadsCleanly() {
        val original = PosBackgroundGraceStore.current()
        val observed = mutableListOf<BackgroundGracePreset>()
        val unsubscribe = PosBackgroundGraceStore.addListener { observed += it }
        try {
            PosBackgroundGraceStore.set(BackgroundGracePreset.ONE_HOUR)
            assertEquals(BackgroundGracePreset.ONE_HOUR, PosBackgroundGraceStore.current())
            assertEquals(BackgroundGracePreset.ONE_HOUR, PosBackgroundGraceStore.reloadFromStorage())

            PosBackgroundGraceStore.set(BackgroundGracePreset.FIVE_MINUTES)
            assertEquals(BackgroundGracePreset.FIVE_MINUTES, PosBackgroundGraceStore.current())
            assertEquals(BackgroundGracePreset.FIVE_MINUTES, PosBackgroundGraceStore.reloadFromStorage())

            assertEquals(
                listOf(BackgroundGracePreset.ONE_HOUR, BackgroundGracePreset.FIVE_MINUTES),
                observed,
            )

            unsubscribe()
            PosBackgroundGraceStore.set(BackgroundGracePreset.FOUR_HOURS)
            assertEquals(BackgroundGracePreset.FOUR_HOURS, PosBackgroundGraceStore.current())
            assertEquals(2, observed.size)
        } finally {
            unsubscribe()
            PosBackgroundGraceStore.set(original)
        }
    }

    @Test
    fun monotonicClockIsNonNegativeAndMonotonic() {
        val t0 = posMonotonicMillis()
        val t1 = posMonotonicMillis()
        assertTrue(t0 >= 0L, "Expected non-negative monotonic timestamp, got $t0")
        assertTrue(t1 >= t0, "Expected monotonic clock non-decreasing: t0=$t0 t1=$t1")
    }
}

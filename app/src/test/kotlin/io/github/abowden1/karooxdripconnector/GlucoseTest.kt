package io.github.abowden1.karooxdripconnector

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseTest {
    private val now = 1_800_000_000_000L
    private fun reading(ageMs: Long = 0, mgdl: Double = 100.0, delta: Double? = 0.0, direction: String? = "Flat") =
        Reading(now - ageMs, mgdl, delta, direction)

    @Test fun parsesNewestReading() {
        val json = """[{"date":$now,"sgv":123,"delta":-4.5,"direction":"FortyFiveDown","units_hint":"mmol"},
            {"date":1,"sgv":90}]"""
        val result = parseSgv(json)
        assertEquals(Units.MMOL, result.units)
        assertEquals(listOf(1L, now), result.readings.map { it.date })
        assertEquals(Reading(now, 123.0, -4.5, "FortyFiveDown"), result.readings.last())
    }

    @Test fun parsesMissingOptionalFields() {
        val result = parseSgv("""[{"date":$now,"sgv":123}]""")
        assertNull(result.units)
        assertNull(result.readings.single().changeText(Units.MGDL))
        assertEquals("", result.readings.single().arrow())
    }

    @Test fun emptyListIsNotAFailure() {
        assertEquals(FetchResult.Success(emptyList(), null), parseSgv("[]"))
    }

    @Test fun rejectsAnythingElse() {
        for (bad in listOf("", "<html>", "{}", """[{"sgv":100}]""", """[{"date":1}]""")) {
            assertThrows(bad, JSONException::class.java) { parseSgv(bad) }
        }
    }

    @Test fun oldFromTenMinutes() {
        assertFalse(reading(10 * MINUTE_MS - 1).isOld(now))
        assertTrue(reading(10 * MINUTE_MS).isOld(now))
    }

    @Test fun ageText() {
        assertEquals("0 min", reading(59_999).ageText(now))
        assertEquals("9 min", reading(10 * MINUTE_MS - 1).ageText(now))
        assertEquals("10 min old", reading(10 * MINUTE_MS).ageText(now))
        assertEquals("1 h 5 min old", reading(65 * MINUTE_MS).ageText(now))
    }

    @Test fun smallClockDifferenceIsFineButLargeOneIsNotTrusted() {
        assertEquals("0 min", reading(-MINUTE_MS).ageText(now))
        assertFalse(reading(-MINUTE_MS).isOld(now))
        assertEquals("Check clock", reading(-6 * MINUTE_MS).ageText(now))
        assertTrue(reading(-6 * MINUTE_MS).isOld(now))
    }

    @Test fun convertsUnits() {
        assertEquals("100", reading().valueText(Units.MGDL))
        assertEquals("5.5", reading().valueText(Units.MMOL))
        assertEquals("+8", reading(delta = 7.6).changeText(Units.MGDL))
        assertEquals("-8", reading(delta = -8.0).changeText(Units.MGDL))
        assertEquals("0", reading(delta = -0.3).changeText(Units.MGDL))
        assertEquals("+0.4", reading(delta = 8.0).changeText(Units.MMOL))
        assertEquals("0.0", reading(delta = -0.3).changeText(Units.MMOL))
    }

    @Test fun outOfRangeValues() {
        assertEquals("?", reading(mgdl = 5.0).valueText(Units.MGDL))
        assertEquals("LOW", reading(mgdl = 39.0).valueText(Units.MMOL))
        assertEquals("40", reading(mgdl = 40.0).valueText(Units.MGDL))
        assertEquals("HIGH", reading(mgdl = 400.0).valueText(Units.MGDL))
    }

    @Test fun rangeIncludesBothEnds() {
        assertEquals(Range.LOW, reading(mgdl = 89.0).range(now, Limits(), Units.MGDL))
        assertEquals(Range.IN_RANGE, reading(mgdl = 90.0).range(now, Limits(), Units.MGDL))
        assertEquals(Range.IN_RANGE, reading(mgdl = 200.0).range(now, Limits(), Units.MGDL))
        assertEquals(Range.HIGH, reading(mgdl = 201.0).range(now, Limits(), Units.MGDL))
    }

    @Test fun oldReadingsAndErrorCodesHaveNoRange() {
        assertNull(reading(ageMs = 10 * MINUTE_MS).range(now, Limits(), Units.MGDL))
        assertNull(reading(mgdl = 5.0).range(now, Limits(), Units.MGDL))
    }

    @Test fun failureKeepsReadingAndSuccessClearsProblem() {
        val good = GlucoseState().after(FetchResult.Success(listOf(reading()), Units.MMOL))
        val failed = good.after(FetchResult.Failure(Problem.WIFI_ON))
        assertEquals(good.copy(problem = Problem.WIFI_ON), failed)
        assertEquals(good, failed.after(FetchResult.Success(listOf(reading()), null)))
        assertNull(failed.after(FetchResult.Success(emptyList(), null)).reading)
    }

    @Test fun schedulesFetches() {
        assertEquals(0, nextFetchDelay(now, null, null))
        assertEquals(MINUTE_MS, nextFetchDelay(now, null, now))
        assertEquals(3 * MINUTE_MS + 15_000, nextFetchDelay(now, now - 2 * MINUTE_MS, now))
        assertEquals(10_000, nextFetchDelay(now, null, now, Problem.WIFI_ON))
        assertEquals(MINUTE_MS, nextFetchDelay(now, null, now, Problem.CANT_REACH_PHONE))
        // Late reading: once a minute
        assertEquals(MINUTE_MS, nextFetchDelay(now, now - 8 * MINUTE_MS, now))
        // Field reattached long after the last fetch
        assertEquals(0, nextFetchDelay(now, now - 60 * MINUTE_MS, now - 55 * MINUTE_MS))
        // A wrong clock can't stop fetching
        assertEquals(5 * MINUTE_MS + 15_000, nextFetchDelay(now, now + 600 * MINUTE_MS, now))
    }

    @Test fun mergesNewReadingsWithoutDuplicates() {
        val old = listOf(reading(10 * MINUTE_MS), reading(5 * MINUTE_MS))
        val state = GlucoseState(readings = old).after(FetchResult.Success(listOf(reading(5 * MINUTE_MS), reading()), null))
        assertEquals(listOf(10L, 5L, 0L), state.readings.map { (now - it.date) / MINUTE_MS })
    }

    @Test fun dropsReadingsOlderThanADay() {
        val state = GlucoseState(readings = listOf(reading(25 * 60 * MINUTE_MS)))
            .after(FetchResult.Success(listOf(reading()), null))
        assertEquals(1, state.readings.size)
    }

    @Test fun graphCoversRideWithThreeHourMinimum() {
        val hour = 60 * MINUTE_MS
        assertEquals(now - 3 * hour, graphStart(now, null))
        assertEquals(now - 3 * hour, graphStart(now, now - hour))
        assertEquals(now - 5 * hour, graphStart(now, now - 5 * hour))
        assertEquals(now - 24 * hour, graphStart(now, now - 40 * hour))
    }

    @Test fun fetchesHistoryOnceThenOnlyWhatIsMissing() {
        val start = now - 180 * MINUTE_MS
        assertEquals(38, readingsToFetch(now, null, null, start))
        assertEquals(3, readingsToFetch(now, now - 5 * MINUTE_MS, start, start))
        // 40 minutes out of range
        assertEquals(10, readingsToFetch(now, now - 40 * MINUTE_MS, start, start))
        // Ride start turns out to be earlier than the history we have
        assertEquals(62, readingsToFetch(now, now, start, now - 300 * MINUTE_MS))
    }

    @Test fun rangeUsesTheRidersLimits() {
        val limits = Limits(low = 70.0, high = 180.0)
        assertEquals(Range.IN_RANGE, reading(mgdl = 70.0).range(now, limits, Units.MGDL))
        assertEquals(Range.LOW, reading(mgdl = 69.0).range(now, limits, Units.MGDL))
        assertEquals(Range.HIGH, reading(mgdl = 181.0).range(now, limits, Units.MGDL))
    }

    @Test fun mmolColorsAgreeWithTheNumberShown() {
        val limits = Limits(low = 3.9 * 18.0182) // 70.27 mg/dL
        assertEquals("3.9", reading(mgdl = 70.0).valueText(Units.MMOL))
        assertEquals(Range.IN_RANGE, reading(mgdl = 70.0).range(now, limits, Units.MMOL))
        assertEquals(Range.LOW, reading(mgdl = 68.0).range(now, limits, Units.MMOL))
    }

    @Test fun stepsLimits() {
        assertEquals(Limits(85.0, 200.0), Limits().stepLow(-1, Units.MGDL))
        assertEquals(Limits(90.0, 205.0), Limits().stepHigh(1, Units.MGDL))
        assertEquals("5.1", formatGlucose(Limits().stepLow(1, Units.MMOL).low, Units.MMOL))
        assertEquals("11.0", formatGlucose(Limits().stepHigh(-1, Units.MMOL).high, Units.MMOL))
    }

    @Test fun limitsStaySensible() {
        assertEquals(Limits(40.0, 200.0), Limits(40.0, 200.0).stepLow(-1, Units.MGDL))
        assertEquals(Limits(90.0, 350.0), Limits(90.0, 350.0).stepHigh(1, Units.MGDL))
        assertEquals(Limits(100.0, 120.0), Limits(100.0, 120.0).stepLow(1, Units.MGDL))
        assertEquals(Limits(100.0, 120.0), Limits(100.0, 120.0).stepHigh(-1, Units.MGDL))
    }
}

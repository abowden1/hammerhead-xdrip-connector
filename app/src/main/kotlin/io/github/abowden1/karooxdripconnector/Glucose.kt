package io.github.abowden1.karooxdripconnector

import org.json.JSONArray
import java.util.Locale
import kotlin.math.roundToInt

const val MINUTE_MS = 60_000L
private const val OLD_AFTER_MS = 10 * MINUTE_MS
private const val MAX_CLOCK_SKEW_MS = 5 * MINUTE_MS
private const val MGDL_PER_MMOL = 18.0182

// New readings come every 5 minutes. Allow a little time for xDrip to receive one.
private const val READING_INTERVAL_MS = 5 * MINUTE_MS
private const val NEXT_READING_MS = READING_INTERVAL_MS + 15_000L

private const val WIFI_RETRY_MS = 10_000L

private const val MIN_GRAPH_MS = 180 * MINUTE_MS
private const val MAX_HISTORY_MS = 24 * 60 * MINUTE_MS

const val DEFAULT_LOW = 90.0
const val DEFAULT_HIGH = 200.0
private const val LOWEST_LIMIT = 40.0
private const val HIGHEST_LIMIT = 350.0
private const val MIN_LIMIT_GAP = 20.0

enum class Range { LOW, IN_RANGE, HIGH }

enum class Units { MGDL, MMOL }

/** The rider's target range in mg/dL, both ends included. Used for colors only. */
data class Limits(val low: Double = DEFAULT_LOW, val high: Double = DEFAULT_HIGH) {
    /** One tap up (1) or down (-1). Returns the same limits if that would go too far. */
    fun stepLow(direction: Int, units: Units) = copy(low = step(low, direction, units)).orKeep()
    fun stepHigh(direction: Int, units: Units) = copy(high = step(high, direction, units)).orKeep()

    private fun Limits.orKeep() =
        if (low >= LOWEST_LIMIT && high <= HIGHEST_LIMIT && high - low >= MIN_LIMIT_GAP) this else this@Limits
}

/** Steps of 5 mg/dL or 0.1 mmol/L */
private fun step(mgdl: Double, direction: Int, units: Units): Double =
    if (units == Units.MMOL) {
        (asShown(mgdl, units) + direction) / 10.0 * MGDL_PER_MMOL
    } else {
        ((mgdl / 5).roundToInt() + direction) * 5.0
    }

/** Whole mg/dL or tenths of mmol/L, so that colors always agree with the number on screen. */
private fun asShown(mgdl: Double, units: Units): Int =
    (if (units == Units.MMOL) mgdl / MGDL_PER_MMOL * 10 else mgdl).roundToInt()

data class Reading(
    /** When it was measured, not when it was fetched */
    val date: Long,
    val mgdl: Double,
    /** Per 5 minutes */
    val deltaMgdl: Double?,
    val direction: String?,
)

enum class Problem { CANT_REACH_PHONE, WIFI_ON, BAD_RESPONSE }

sealed class FetchResult {
    /** [readings] is oldest first, and empty when xDrip answered but has none */
    data class Success(val readings: List<Reading>, val units: Units?) : FetchResult()
    data class Failure(val problem: Problem) : FetchResult()
}

data class GlucoseState(
    val fetched: Boolean = false,
    /** Oldest first */
    val readings: List<Reading> = emptyList(),
    val units: Units = Units.MGDL,
    val problem: Problem? = null,
    val rideStart: Long? = null,
    val limits: Limits = Limits(),
) {
    val reading: Reading? get() = readings.lastOrNull()

    /** A failure keeps the last reading, whose age shows how far to trust it. */
    fun after(result: FetchResult) = when (result) {
        is FetchResult.Success -> copy(
            fetched = true,
            readings = if (result.readings.isEmpty()) emptyList() else merge(readings, result.readings),
            units = result.units ?: units,
            problem = null,
        )
        is FetchResult.Failure -> copy(problem = result.problem)
    }
}

private fun merge(old: List<Reading>, new: List<Reading>): List<Reading> {
    val all = (old + new).associateBy { it.date }.values.sortedBy { it.date }
    return all.filter { all.last().date - it.date <= MAX_HISTORY_MS }
}

/** The graph covers the ride so far, but at least 3 hours. */
fun graphStart(now: Long, rideStart: Long?): Long =
    minOf(rideStart ?: now, now - MIN_GRAPH_MS).coerceAtLeast(now - MAX_HISTORY_MS)

/**
 * How many readings to ask for. [coveredFrom] is the start of the history already fetched, if any.
 * After a dropped connection this is enough to fill the gap.
 */
fun readingsToFetch(now: Long, newest: Long?, coveredFrom: Long?, start: Long): Int {
    val haveHistory = newest != null && coveredFrom != null && start >= coveredFrom
    val from = if (haveHistory) maxOf(newest!!, start) else start
    return ((now - from).coerceIn(0, MAX_HISTORY_MS) / READING_INTERVAL_MS).toInt() + 2
}

/** Parses `/sgv.json`, which is newest first. Throws [org.json.JSONException] if it is not what xDrip sends. */
fun parseSgv(json: String): FetchResult.Success {
    val array = JSONArray(json)
    val readings = (0 until array.length()).map { index ->
        val item = array.getJSONObject(index)
        Reading(
            date = item.getLong("date"),
            mgdl = item.getDouble("sgv"),
            deltaMgdl = item.optDouble("delta").takeUnless { it.isNaN() },
            direction = item.optString("direction"),
        )
    }
    // Only the first record has the units.
    val units = when (array.optJSONObject(0)?.optString("units_hint")) {
        "mmol" -> Units.MMOL
        "mgdl" -> Units.MGDL
        else -> null
    }
    return FetchResult.Success(readings.sortedBy { it.date }, units)
}

/** True from 10 minutes, or if the reading is so far in the future that its age can't be known. */
fun Reading.isOld(now: Long) = now - date >= OLD_AFTER_MS || clockIsWrong(now)

private fun Reading.clockIsWrong(now: Long) = date - now > MAX_CLOCK_SKEW_MS

fun Reading.ageText(now: Long): String {
    if (clockIsWrong(now)) return "Check clock"
    val minutes = (now - date).coerceAtLeast(0) / MINUTE_MS
    val age = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
    return if (isOld(now)) "$age old" else age
}

/** xDrip can pass on sensor error codes, which are not glucose. */
private fun Reading.isErrorCode() = mgdl <= 12

/** Null when there is no trustworthy value, so an old number is never coloured as if it were current. */
fun Reading.range(now: Long, limits: Limits, units: Units): Range? =
    if (isOld(now)) null else rangeWhenMeasured(limits, units)

/** For the graph, where the position already shows the age. */
fun Reading.rangeWhenMeasured(limits: Limits, units: Units): Range? = when {
    isErrorCode() -> null
    asShown(mgdl, units) < asShown(limits.low, units) -> Range.LOW
    asShown(mgdl, units) > asShown(limits.high, units) -> Range.HIGH
    else -> Range.IN_RANGE
}

fun formatGlucose(mgdl: Double, units: Units): String =
    if (units == Units.MMOL) String.format(Locale.US, "%.1f", mgdl / MGDL_PER_MMOL) else mgdl.roundToInt().toString()

fun Reading.valueText(units: Units): String = when {
    isErrorCode() -> "?"
    mgdl < 40 -> "LOW"
    mgdl >= 400 -> "HIGH"
    else -> formatGlucose(mgdl, units)
}

fun Reading.changeText(units: Units): String? {
    val delta = deltaMgdl ?: return null
    return if (units == Units.MMOL) {
        val tenths = (delta / MGDL_PER_MMOL * 10).roundToInt()
        if (tenths == 0) "0.0" else String.format(Locale.US, "%+.1f", tenths / 10.0)
    } else {
        val rounded = delta.roundToInt()
        if (rounded > 0) "+$rounded" else "$rounded"
    }
}

fun Reading.arrow(): String = when (direction) {
    "DoubleUp" -> "↑↑"
    "SingleUp" -> "↑"
    "FortyFiveUp" -> "↗"
    "Flat" -> "→"
    "FortyFiveDown" -> "↘"
    "SingleDown" -> "↓"
    "DoubleDown" -> "↓↓"
    else -> ""
}

/**
 * Wait until the next reading is due. If it is late or the last fetch failed, retry once a minute.
 * With Wi-Fi on, retry sooner: the Karoo turns it off just after the ride screen opens.
 */
fun nextFetchDelay(now: Long, readingDate: Long?, lastAttempt: Long?, problem: Problem? = null): Long {
    val due = readingDate?.plus(NEXT_READING_MS) ?: 0
    val retryAfter = if (problem == Problem.WIFI_ON) WIFI_RETRY_MS else MINUTE_MS
    val retry = lastAttempt?.plus(retryAfter) ?: 0
    return (maxOf(due, retry) - now).coerceIn(0, NEXT_READING_MS)
}

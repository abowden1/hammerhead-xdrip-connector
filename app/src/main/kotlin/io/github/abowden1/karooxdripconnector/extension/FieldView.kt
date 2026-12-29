package io.github.abowden1.karooxdripconnector.extension

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import io.github.abowden1.karooxdripconnector.GlucoseRepository
import io.github.abowden1.karooxdripconnector.GlucoseState
import io.github.abowden1.karooxdripconnector.MINUTE_MS
import io.github.abowden1.karooxdripconnector.Problem
import io.github.abowden1.karooxdripconnector.R
import io.github.abowden1.karooxdripconnector.Range
import io.github.abowden1.karooxdripconnector.Reading
import io.github.abowden1.karooxdripconnector.ageText
import io.github.abowden1.karooxdripconnector.arrow
import io.github.abowden1.karooxdripconnector.changeText
import io.github.abowden1.karooxdripconnector.isOld
import io.github.abowden1.karooxdripconnector.range
import io.github.abowden1.karooxdripconnector.valueText
import io.hammerhead.karooext.internal.ViewEmitter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

// Shared by the number fields and the graph.

// The Karoo drops view updates closer together than about 1 second.
private const val MIN_UPDATE_GAP_MS = 1_100L

/** Redraws when the state changes, and each time the age goes up a minute, until the view is detached. */
fun showLive(
    scope: CoroutineScope,
    repository: GlucoseRepository,
    emitter: ViewEmitter,
    render: (GlucoseState, Long) -> RemoteViews,
) {
    val job = scope.launch {
        var lastUpdate = 0L
        repository.state.collectLatest { state ->
            while (true) {
                delay(lastUpdate + MIN_UPDATE_GAP_MS - SystemClock.elapsedRealtime())
                val now = System.currentTimeMillis()
                emitter.updateView(render(state, now))
                lastUpdate = SystemClock.elapsedRealtime()
                val age = now - (state.reading?.date ?: now)
                delay(MINUTE_MS - age.mod(MINUTE_MS))
            }
        }
    }
    emitter.setCancellable { job.cancel() }
}

fun RemoteViews.showText(id: Int, content: CharSequence, sizePx: Float, color: Int) {
    setViewVisibility(id, if (content.isEmpty()) View.GONE else View.VISIBLE)
    setTextViewText(id, content)
    setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, sizePx)
    setTextColor(id, color)
}

/** Shown in place of a value when there is no reading at all. */
fun emptyMessage(context: Context, state: GlucoseState): String = context.getString(
    when (state.problem) {
        Problem.CANT_REACH_PHONE -> R.string.cant_reach_phone
        Problem.WIFI_ON -> R.string.wifi_on
        Problem.BAD_RESPONSE -> R.string.bad_response
        null -> if (state.fetched) R.string.no_data else R.string.connecting
    },
)

/** Fills the value, arrow and detail text views, which have the same ids in both layouts. */
fun RemoteViews.showReading(
    context: Context,
    state: GlucoseState,
    reading: Reading,
    now: Long,
    colored: Boolean,
    valueWidth: Float,
    valueHeight: Float,
    detailWidth: Float,
    detailHeight: Float,
) {
    val old = reading.isOld(now)
    val text = context.getColor(R.color.field_text)
    val color = when {
        old -> context.getColor(R.color.field_old)
        colored -> rangeColor(context, reading.range(now, state.limits, state.units))
        else -> text
    }
    val value = reading.valueText(state.units)
    val arrow = if (old) "" else reading.arrow()
    // Only two lines fit in a short field, so a problem takes the place of the change.
    val note = when (state.problem) {
        Problem.CANT_REACH_PHONE -> context.getString(R.string.cant_reach_phone_short)
        Problem.WIFI_ON -> context.getString(R.string.wifi_on)
        Problem.BAD_RESPONSE -> context.getString(R.string.bad_response)
        null -> if (old) null else reading.changeText(state.units)
    }
    val detail = listOfNotNull(note, reading.ageText(now)).joinToString("  ")

    val valueSize = fit(value + arrow, valueWidth, valueHeight)
    val shownValue = SpannableString(value).apply {
        if (old) setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    showText(R.id.value, shownValue, valueSize, color)
    showText(R.id.arrow, arrow, valueSize, color)
    showText(
        R.id.detail,
        detail,
        fit(detail, detailWidth, detailHeight),
        if (old) context.getColor(R.color.field_warning) else text,
    )
}

fun rangeColor(context: Context, range: Range?): Int = context.getColor(
    when (range) {
        Range.LOW -> R.color.range_low
        Range.IN_RANGE -> R.color.range_ok
        Range.HIGH -> R.color.range_high
        null -> R.color.field_text
    },
)

/** Largest text size in px at which [text] fits on one line of [width] by [lineHeight] px. */
fun fit(text: String, width: Float, lineHeight: Float): Float {
    val paint = Paint().apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = 100f
    }
    // The Karoo's font is taller than Android's usual one, so measure it.
    val metrics = paint.fontMetrics
    val byHeight = lineHeight / (metrics.descent - metrics.ascent) * 100f
    val measured = paint.measureText(text)
    return if (measured == 0f) byHeight else minOf(byHeight, width * 0.97f / measured * 100f)
}

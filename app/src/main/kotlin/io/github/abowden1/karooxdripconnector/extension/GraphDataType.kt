package io.github.abowden1.karooxdripconnector.extension

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import io.github.abowden1.karooxdripconnector.GlucoseRepository
import io.github.abowden1.karooxdripconnector.GlucoseState
import io.github.abowden1.karooxdripconnector.MINUTE_MS
import io.github.abowden1.karooxdripconnector.R
import io.github.abowden1.karooxdripconnector.Range
import io.github.abowden1.karooxdripconnector.Reading
import io.github.abowden1.karooxdripconnector.Settings
import io.github.abowden1.karooxdripconnector.formatGlucose
import io.github.abowden1.karooxdripconnector.graphStart
import io.github.abowden1.karooxdripconnector.rangeWhenMeasured
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import kotlinx.coroutines.CoroutineScope
import kotlin.math.sin

private const val HOUR_MS = 60 * MINUTE_MS
private const val AXIS_MIN = 40.0
private const val AXIS_MAX = 400.0

class GraphDataType(
    private val repository: GlucoseRepository,
    private val scope: CoroutineScope,
) : DataTypeImpl(EXTENSION_ID, "glucose-graph") {

    override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
        emitter.onNext(UpdateGraphicConfig(showHeader = false))

        // Redraw the graph only for a new reading or changed settings, or every 10 minutes without one so its right edge stays "now".
        var drawnFor: Any? = null
        var graph: Bitmap? = null
        fun render(state: GlucoseState, now: Long): RemoteViews {
            val key = listOf(
                state.readings,
                state.units,
                state.limits,
                state.reading?.let { (now - it.date) / (10 * MINUTE_MS) },
                context.getColor(R.color.field_background),
            )
            if (key != drawnFor) {
                val (width, height) = graphSize(config)
                graph = drawGraph(context, state, now, width, height)
                drawnFor = key
            }
            return render(context, config, state, now, graph)
        }

        if (config.preview) {
            val now = System.currentTimeMillis()
            emitter.updateView(render(sampleState(Settings.get(context), now), now))
        } else {
            showLive(scope, repository, emitter, ::render)
        }
    }

    private fun headerHeight(config: ViewConfig) = (config.viewSize.second * 0.3f).coerceAtMost(120f)

    private fun graphSize(config: ViewConfig): Pair<Int, Int> {
        val (width, height) = config.viewSize
        return width.coerceAtLeast(1) to (height - headerHeight(config)).toInt().coerceAtLeast(1)
    }

    private fun render(
        context: Context,
        config: ViewConfig,
        state: GlucoseState,
        now: Long,
        graph: Bitmap?,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.graph_field)
        val (width, height) = config.viewSize
        views.setInt(R.id.root, "setBackgroundColor", context.getColor(R.color.field_background))
        views.setInt(R.id.root, "setGravity", Gravity.CENTER)

        val reading = state.reading
        views.setViewVisibility(R.id.graph, if (reading == null) View.GONE else View.VISIBLE)
        if (reading == null) {
            val message = emptyMessage(context, state)
            val text = context.getColor(R.color.field_text)
            views.showText(R.id.value, message, fit(message, width * 0.8f, height * 0.3f), text)
            views.showText(R.id.arrow, "", 0f, text)
            views.showText(R.id.detail, "", 0f, text)
        } else {
            val header = headerHeight(config)
            views.setImageViewBitmap(R.id.graph, graph)
            views.showReading(
                context, state, reading, now, colored = true,
                valueWidth = width * 0.45f, valueHeight = header * 0.95f,
                detailWidth = width * 0.45f, detailHeight = header * 0.5f,
            )
        }
        return views
    }
}

/** One dot per reading, never joined, so missing readings leave a gap. */
private fun drawGraph(context: Context, state: GlucoseState, now: Long, width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val start = graphStart(now, state.rideStart)
    val shown = state.readings.filter { it.date >= start && it.rangeWhenMeasured(state.limits, state.units) != null }

    val labelSize = (height * 0.12f).coerceIn(14f, 28f)
    val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.field_old)
        strokeWidth = 1f
        textSize = labelSize
    }
    val top = labelSize
    val bottom = height - labelSize * 1.5f
    val left = labelSize * 0.5f
    val right = width - labelSize * 0.75f

    val axisMax = maxOf(state.limits.high + 50, (shown.maxOfOrNull { it.mgdl } ?: 0.0) + 20).coerceAtMost(AXIS_MAX)
    fun x(time: Long) = left + (right - left) * (time - start) / (now - start)
    fun y(mgdl: Double): Float {
        val part = (mgdl.coerceIn(AXIS_MIN, axisMax) - AXIS_MIN) / (axisMax - AXIS_MIN)
        return (bottom - (bottom - top) * part).toFloat()
    }

    // Hours before now, with about 3 to 6 labels
    val span = now - start
    val step = (span / HOUR_MS / 6 + 1) * HOUR_MS
    grid.textAlign = Paint.Align.CENTER
    var back = step
    while (back < span) {
        val at = x(now - back)
        grid.alpha = 80
        canvas.drawLine(at, top, at, bottom, grid)
        grid.alpha = 255
        canvas.drawText("-${back / HOUR_MS}h", at, height - labelSize * 0.3f, grid)
        back += step
    }

    // Low and high guide lines
    grid.textAlign = Paint.Align.LEFT
    for ((limit, range) in listOf(state.limits.low to Range.LOW, state.limits.high to Range.HIGH)) {
        val line = Paint().apply {
            color = rangeColor(context, range)
            strokeWidth = 2f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        }
        canvas.drawLine(left, y(limit), right, y(limit), line)
        // Outside the target range, where there are usually fewer dots to cover
        val offset = if (range == Range.LOW) labelSize else -labelSize * 0.25f
        canvas.drawText(formatGlucose(limit, state.units), left, y(limit) + offset, grid)
    }

    val spacing = (right - left) * 5 * MINUTE_MS / span
    val radius = (spacing * 0.42f).coerceIn(2.5f, 6f)
    val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    for (reading in shown) {
        dot.color = rangeColor(context, reading.rangeWhenMeasured(state.limits, state.units))
        canvas.drawCircle(x(reading.date.coerceAtMost(now)), y(reading.mgdl), radius, dot)
    }
    return bitmap
}

/** Made-up readings with a gap, for the page editor. */
private fun sampleState(settings: Settings, now: Long): GlucoseState {
    val readings = (36 downTo 0).filter { it !in 14..18 }.map { back ->
        Reading(now - 2 * MINUTE_MS - back * 5 * MINUTE_MS, 145 + 75 * sin(back / 5.0), 3.0, "Flat")
    }
    return GlucoseState(
        fetched = true,
        readings = readings,
        units = settings.units.value,
        limits = settings.limits.value,
    )
}

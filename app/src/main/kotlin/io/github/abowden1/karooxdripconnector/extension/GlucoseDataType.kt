package io.github.abowden1.karooxdripconnector.extension

import android.content.Context
import android.view.Gravity
import android.widget.RemoteViews
import io.github.abowden1.karooxdripconnector.GlucoseRepository
import io.github.abowden1.karooxdripconnector.GlucoseState
import io.github.abowden1.karooxdripconnector.MINUTE_MS
import io.github.abowden1.karooxdripconnector.R
import io.github.abowden1.karooxdripconnector.Reading
import io.github.abowden1.karooxdripconnector.Settings
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import kotlinx.coroutines.CoroutineScope

class GlucoseDataType(
    typeId: String,
    /** Color the number and arrow to show low, in range or high */
    private val colored: Boolean,
    private val repository: GlucoseRepository,
    private val scope: CoroutineScope,
) : DataTypeImpl(EXTENSION_ID, typeId) {

    override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
        emitter.onNext(UpdateGraphicConfig(showHeader = false))

        if (config.preview) {
            val now = System.currentTimeMillis()
            val settings = Settings.get(context)
            val sample = GlucoseState(
                fetched = true,
                readings = listOf(Reading(now - 2 * MINUTE_MS, 112.0, 3.0, "Flat")),
                units = settings.units.value,
                limits = settings.limits.value,
            )
            emitter.updateView(render(context, config, sample, now))
        } else {
            showLive(scope, repository, emitter) { state, now -> render(context, config, state, now) }
        }
    }

    private fun render(context: Context, config: ViewConfig, state: GlucoseState, now: Long): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.glucose_field)
        val (width, height) = config.viewSize
        val side = (width * 0.04f).toInt()
        val usable = width - 2f * side

        views.setViewPadding(R.id.root, side, 0, side, 0)
        views.setInt(R.id.root, "setBackgroundColor", context.getColor(R.color.field_background))
        views.setInt(
            R.id.root,
            "setGravity",
            Gravity.CENTER_VERTICAL or when (config.alignment) {
                ViewConfig.Alignment.LEFT -> Gravity.LEFT
                ViewConfig.Alignment.CENTER -> Gravity.CENTER_HORIZONTAL
                ViewConfig.Alignment.RIGHT -> Gravity.RIGHT
            },
        )

        val reading = state.reading
        if (reading == null) {
            val message = emptyMessage(context, state)
            val text = context.getColor(R.color.field_text)
            views.showText(R.id.value, message, fit(message, usable, height * 0.4f), text)
            views.showText(R.id.arrow, "", 0f, text)
            views.showText(R.id.detail, "", 0f, text)
        } else {
            views.showReading(
                context, state, reading, now, colored,
                valueWidth = usable, valueHeight = height * 0.66f,
                detailWidth = usable, detailHeight = height * 0.28f,
            )
        }
        return views
    }
}

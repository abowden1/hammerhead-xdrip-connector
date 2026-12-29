package io.github.abowden1.karooxdripconnector.extension

import io.github.abowden1.karooxdripconnector.BuildConfig
import io.github.abowden1.karooxdripconnector.GlucoseRepository
import io.github.abowden1.karooxdripconnector.Settings
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.KarooExtension
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

const val EXTENSION_ID = "hammerhead-xdrip-connector"

class XdripExtension : KarooExtension(EXTENSION_ID, BuildConfig.VERSION_NAME) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val karoo by lazy { KarooSystemService(this) }
    private val repository by lazy { GlucoseRepository(this, karoo, Settings.get(this), scope) }

    override val types by lazy {
        listOf(
            GlucoseDataType("glucose", colored = false, repository, scope),
            GlucoseDataType("glucose-color", colored = true, repository, scope),
            GraphDataType(repository, scope),
        )
    }

    override fun onCreate() {
        super.onCreate()
        karoo.connect()
    }

    override fun onDestroy() {
        scope.cancel()
        karoo.disconnect()
        super.onDestroy()
    }
}

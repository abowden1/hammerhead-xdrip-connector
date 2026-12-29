package io.github.abowden1.karooxdripconnector

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.RemoteException
import android.util.Log
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.HttpResponseState
import io.hammerhead.karooext.models.KarooEvent
import io.hammerhead.karooext.models.KarooEventParams
import io.hammerhead.karooext.models.OnHttpResponse
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.StreamState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException

private const val TAG = "XdripConnector"

// 127.0.0.1 is the phone: the Companion app makes the request there.
private const val URL = "http://127.0.0.1:17580/sgv.json?brief_mode=Y&count="
private const val TIMEOUT_MS = 45_000L
private const val RIDE_TIME_TIMEOUT_MS = 1_000L

/** The only place that fetches. It runs only while something collects [state]. */
class GlucoseRepository(
    private val context: Context,
    private val karoo: KarooSystemService,
    private val settings: Settings,
    scope: CoroutineScope,
) {
    @Volatile private var current = GlucoseState()
    @Volatile private var lastAttempt: Long? = null
    @Volatile private var coveredFrom: Long? = null

    // The 5 s grace period avoids restarting when the rider changes page.
    private val fetched: StateFlow<GlucoseState> = flow {
        while (true) {
            delay(nextFetchDelay(System.currentTimeMillis(), current.reading?.date, lastAttempt, current.problem))
            val rideStart = rideStart()
            val now = System.currentTimeMillis()
            val start = graphStart(now, rideStart)
            val count = readingsToFetch(now, current.reading?.date, coveredFrom, start)
            val result = fetch(count)
            lastAttempt = System.currentTimeMillis()
            if (result is FetchResult.Success) {
                result.units?.let(settings::setUnits)
                coveredFrom = if (result.readings.isEmpty()) null else minOf(coveredFrom ?: start, start)
            }
            current = current.after(result).copy(rideStart = rideStart)
            emit(current)
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), current)

    /** Also updates straight away when the rider changes the range. */
    val state: Flow<GlucoseState> = combine(fetched, settings.limits) { state, limits -> state.copy(limits = limits) }

    private suspend fun fetch(count: Int): FetchResult {
        // Null on timeout or if the Karoo system reports an error
        val response = await(
            OnHttpResponse.MakeHttpRequest("GET", URL + count, waitForConnection = false),
            TIMEOUT_MS,
        ) { event: OnHttpResponse -> event.state as? HttpResponseState.Complete }
        // Never log the body: it holds real glucose data.
        Log.i(TAG, "count=$count status=${response?.statusCode} bytes=${response?.body?.size} " +
            "error=${response?.error?.lineSequence()?.firstOrNull()}")
        if (response?.statusCode == 200) {
            try {
                return parseSgv(response.body?.decodeToString().orEmpty()).also { result ->
                    val minutes = result.readings.run { if (isEmpty()) 0 else (last().date - first().date) / MINUTE_MS }
                    Log.i(TAG, "${result.readings.size} readings over $minutes min")
                }
            } catch (e: JSONException) {
                Log.w(TAG, "Reply was not xDrip JSON")
            }
        }
        return FetchResult.Failure(
            when {
                isWifiOn() -> Problem.WIFI_ON
                response == null || response.statusCode == 0 -> Problem.CANT_REACH_PHONE
                else -> Problem.BAD_RESPONSE
            },
        )
    }

    /** Null when no ride is being recorded. */
    private suspend fun rideStart(): Long? {
        val elapsed = await(
            OnStreamState.StartStreaming(DataType.Type.RIDE_TIME),
            RIDE_TIME_TIMEOUT_MS,
        ) { event: OnStreamState -> (event.state as? StreamState.Streaming)?.dataPoint?.singleValue }
        return elapsed?.takeIf { it > 0 }?.let { System.currentTimeMillis() - it.toLong() }
    }

    /** Waits for the first event that [pick] accepts, then always removes the consumer. */
    private suspend inline fun <reified E : KarooEvent, R : Any> await(
        params: KarooEventParams,
        timeoutMs: Long,
        crossinline pick: (E) -> R?,
    ): R? {
        val result = CompletableDeferred<R?>()
        var consumerId: String? = null
        return try {
            consumerId = karoo.addConsumer<E>(
                params,
                onError = { result.complete(null) },
                onComplete = { result.complete(null) },
            ) { event -> pick(event)?.let { result.complete(it) } }
            withTimeoutOrNull(timeoutMs) { result.await() }
        } catch (e: RemoteException) {
            null
        } finally {
            try {
                consumerId?.let(karoo::removeConsumer)
            } catch (e: RemoteException) {
                Log.w(TAG, "Karoo system went away")
            }
        }
    }

    private fun isWifiOn(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        return manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }
}

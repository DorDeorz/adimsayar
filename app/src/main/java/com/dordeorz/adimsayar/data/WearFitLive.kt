package com.dordeorz.adimsayar.data

import android.content.Context
import android.util.Log
import com.dordeorz.adimsayar.band.BandResult
import com.dordeorz.adimsayar.band.WearFitBand
import com.dordeorz.adimsayar.band.XiaomiBand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import java.util.concurrent.Executors

/**
 * Keeps a WearFit watch (HK series) connected while its notifications are on, as [BandLive] does for
 * Xiaomi bands, so a notification reaches the watch at once. Syncs and notifications use the open link
 * through [use]; without one they connect once by themselves.
 */
object WearFitLive {

    private const val CHECK_MS = 5_000L
    private const val RETRY_MIN_MS = 30_000L
    private const val RETRY_MAX_MS = 10 * 60 * 1000L
    private const val STABLE_MS = 5 * 60 * 1000L

    private val scope = CoroutineScope(
        SupervisorJob() + Executors.newSingleThreadExecutor { Thread(it, "FitWrenWearFitLive") }.asCoroutineDispatcher(),
    )
    private var job: Job? = null

    @Volatile
    private var band: WearFitBand? = null

    val connected: Boolean get() = band?.alive == true

    @Synchronized
    fun refresh(context: Context) {
        val app = context.applicationContext
        val wanted = BandNotify.wearFitWanted(app) && BandNotify.hasAccess(app)
        if (wanted && job?.isActive != true) {
            job = scope.launch { run(app) }
        } else if (!wanted && job != null) {
            job?.cancel()
            job = null
        }
    }

    @Synchronized
    fun restart(context: Context) {
        job?.cancel()
        job = null
        refresh(context)
    }

    /**
     * Runs [block] on the open link; null when the watch is not connected right now. The caller holds
     * [BandDirect.withLink], so only one action talks to the watch at a time.
     */
    suspend fun <T> use(block: suspend (WearFitBand) -> T): T? {
        val open = band?.takeIf { it.alive } ?: return null
        return block(open)
    }

    private suspend fun run(context: Context) {
        var retry = RETRY_MIN_MS
        try {
            while (coroutineContext.isActive) {
                val address = BandDirect.status(context).address ?: return
                val link = WearFitBand(context, address)
                try {
                    if (link.connect(autoConnect = true) != BandResult.Ok || !link.waitConnected()) {
                        delay(retry)
                        retry = (retry * 2).coerceAtMost(RETRY_MAX_MS)
                        continue
                    }
                    val ready = BandDirect.withLink { link.setUp() }
                    Log.i(XiaomiBand.TAG, "wearfit live: $ready")
                    if (ready != BandResult.Ok) {
                        delay(retry)
                        retry = (retry * 2).coerceAtMost(RETRY_MAX_MS)
                        continue
                    }
                    band = link
                    val since = System.currentTimeMillis()
                    while (link.alive) delay(CHECK_MS)
                    Log.i(XiaomiBand.TAG, "wearfit live: lost")
                    // Only a link that held for a while counts as stable; a watch that drops at once waits longer each time.
                    val stable = System.currentTimeMillis() - since >= STABLE_MS
                    if (stable) retry = RETRY_MIN_MS
                    delay(retry)
                    if (!stable) retry = (retry * 2).coerceAtMost(RETRY_MAX_MS)
                } catch (e: SecurityException) {
                    // Bluetooth permission taken away or Bluetooth turned off: wait and try again instead of crashing.
                    Log.w(XiaomiBand.TAG, "wearfit live failed", e)
                    delay(retry)
                    retry = (retry * 2).coerceAtMost(RETRY_MAX_MS)
                } catch (e: IllegalStateException) {
                    if (e is CancellationException) throw e
                    Log.w(XiaomiBand.TAG, "wearfit live failed", e)
                    delay(retry)
                    retry = (retry * 2).coerceAtMost(RETRY_MAX_MS)
                } finally {
                    band = null
                    link.close()
                }
            }
        } finally {
            band = null
        }
    }
}

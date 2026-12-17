package com.dordeorz.adimsayar.data

import android.content.Context
import android.util.Log
import com.dordeorz.adimsayar.band.BandResult
import com.dordeorz.adimsayar.band.WearFitBand
import com.dordeorz.adimsayar.band.WearFitSession
import com.dordeorz.adimsayar.band.XiaomiBand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * Notifications and calls for WearFit watches (HK series). These watches are not kept connected:
 * each notification connects, writes and disconnects, one at a time, so it reaches the watch a few
 * seconds late but needs no open connection.
 */
object WearFitNotify {

    private val scope = CoroutineScope(
        SupervisorJob() + Executors.newSingleThreadExecutor { Thread(it, "FitWrenWearFitNotify") }.asCoroutineDispatcher(),
    )

    fun notify(context: Context, packageName: String, title: String, body: String) {
        val text = if (title.isEmpty()) body else if (body.isEmpty()) title else "$title: $body"
        if (WearFitSession.plain(text).isEmpty()) return
        send(context, WearFitSession.notification(WearFitSession.source(packageName), text))
    }

    fun call(context: Context, name: String) = send(context, WearFitSession.notification(WearFitSession.SOURCE_CALL, name))

    fun endCall(context: Context) = send(context, WearFitSession.notification(WearFitSession.SOURCE_CALL_END, ""))

    private fun send(context: Context, pieces: List<ByteArray>) {
        val app = context.applicationContext
        val address = BandDirect.status(app).address ?: return
        scope.launch {
            val result = runCatching {
                BandDirect.withLink {
                    // A link that dropped just now fails the write: connect once instead.
                    WearFitLive.use { it.write(pieces) }?.takeIf { it == BandResult.Ok } ?: WearFitBand(app, address).send(pieces)
                }
            }
            result.exceptionOrNull()?.let { Log.w(XiaomiBand.TAG, "wearfit notify failed", it) }
            Log.i(XiaomiBand.TAG, "wearfit notify: ${result.getOrNull()}")
        }
    }
}

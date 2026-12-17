package com.dordeorz.adimsayar.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.dordeorz.adimsayar.R
import com.dordeorz.adimsayar.band.BandFamily
import com.dordeorz.adimsayar.band.BandFile
import com.dordeorz.adimsayar.band.BandModel
import com.dordeorz.adimsayar.band.BandModels
import com.dordeorz.adimsayar.band.HuamiBand
import com.dordeorz.adimsayar.band.HuamiFaceUpload
import com.dordeorz.adimsayar.band.BandResult
import com.dordeorz.adimsayar.band.XiaomiBand
import com.dordeorz.adimsayar.band.XiaomiCrypto
import com.dordeorz.adimsayar.band.WearFitBand
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

class BandStatus(val enabled: Boolean, val address: String?, val name: String?, val hasKey: Boolean, val lastSyncMs: Long, val lastResult: BandResult?) {

    /** WearFit watches connect without a key. */
    val needsKey: Boolean get() = BandModels.find(name)?.needsKey ?: true

    val ready: Boolean get() = address != null && (hasKey || !needsKey)
}

/** A watch the app was set up with once; [key] is kept so switching back needs no new login. */
class SavedBand(val address: String, val name: String?, val family: BandFamily?, val key: String?) {
    val model: BandModel? get() = BandModels.find(name) ?: BandModels.GENERIC_HUAMI.takeIf { family == BandFamily.Huami }
    val label: String get() = BandModels.displayName(name) ?: model?.name ?: address
}

object BandDirect {

    private const val SETTINGS_PREFS = "settings"
    private const val KEY_ENABLED = "band_direct"
    private const val KEY_ADDRESS = "band_direct_address"
    private const val KEY_NAME = "band_direct_name"
    private const val KEY_SECRET = "band_direct_key"
    private const val KEY_LAST_SYNC = "band_direct_last_sync"
    private const val KEY_LAST_RESULT = "band_direct_last_result"
    private const val KEY_NEXT_APP = "band_direct_next_app"
    private const val KEY_NEXT_JOB = "band_direct_next_job"
    private const val KEY_HUAMI_SINCE = "band_direct_huami_since"
    private const val KEY_WEARFIT_SINCE = "band_direct_wearfit_since"
    private const val KEY_WEARFIT_CLEANED = "band_direct_wearfit_cleaned_2"
    private const val KEY_WEARFIT_OWN_FILE = "band_direct_wearfit_own_file"
    private const val KEY_FAMILY = "band_direct_family"
    private const val KEY_SAVED = "band_direct_saved"
    private const val HUAMI_FIRST_DAYS = 7L
    private const val APP_INTERVAL_MS = 5 * 60 * 1000L
    private const val JOB_INTERVAL_MS = 15 * 60 * 1000L - 60 * 1000L
    private const val MERGE_DAYS = 30L

    private val running = Mutex()

    val CONNECT_PERMISSIONS: Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) arrayOf(Manifest.permission.BLUETOOTH_CONNECT) else emptyArray()

    val SCAN_PERMISSIONS: Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun status(context: Context): BandStatus {
        val p = prefs(context)
        return BandStatus(
            enabled = p.getBoolean(KEY_ENABLED, false),
            address = p.getString(KEY_ADDRESS, null),
            name = p.getString(KEY_NAME, null),
            hasKey = p.getString(KEY_SECRET, null) != null,
            lastSyncMs = p.getLong(KEY_LAST_SYNC, 0L),
            lastResult = p.getString(KEY_LAST_RESULT, null)?.let { name -> BandResult.entries.firstOrNull { it.name == name } },
        )
    }

    fun granted(context: Context, permissions: Array<String>): Boolean =
        permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    fun setDevice(context: Context, address: String, name: String?, family: BandFamily? = null) {
        val p = prefs(context)
        val same = p.getString(KEY_ADDRESS, null).equals(address, ignoreCase = true)
        if (!same) rememberCurrent(context)
        val saved = savedBands(context).firstOrNull { it.address.equals(address, ignoreCase = true) }
        // The key in use belongs to the watch being left, unless that watch needs none (a key left from an
        // older setup, such as a Mi Band set up before a WearFit watch): then it stays for the next one.
        val previous = p.getString(KEY_ADDRESS, null)?.let { old -> savedBands(context).firstOrNull { it.address.equals(old, ignoreCase = true) } }
        val keepKey = previous == null || previous.key == null
        p.edit {
            putString(KEY_ADDRESS, address)
            putString(KEY_NAME, name ?: if (same) p.getString(KEY_NAME, null) else saved?.name)
            remove(KEY_LAST_RESULT)
            if (!same) {
                remove(KEY_HUAMI_SINCE)
                remove(KEY_WEARFIT_SINCE)
                remove(KEY_NEXT_APP)
                remove(KEY_NEXT_JOB)
                when {
                    saved?.key != null -> putString(KEY_SECRET, saved.key)
                    !keepKey -> remove(KEY_SECRET)
                }
            }
            when {
                family != null -> putString(KEY_FAMILY, family.name)
                !same && saved?.family != null -> putString(KEY_FAMILY, saved.family.name)
                !same -> remove(KEY_FAMILY)
            }
        }
        rememberCurrent(context)
        if (!same) BandBattery.clear(context)
        BandLive.restart(context)
    }

    fun setKey(context: Context, text: String): Boolean {
        val key = XiaomiCrypto.parseKey(text) ?: return false
        prefs(context).edit {
            putString(KEY_SECRET, key.joinToString("") { "%02x".format(it) })
            remove(KEY_LAST_RESULT)
        }
        rememberCurrent(context)
        BandLive.restart(context)
        return true
    }

    /** Every watch set up so far, the one in use first. */
    fun savedBands(context: Context): List<SavedBand> {
        val p = prefs(context)
        val list = parseSaved(p.getString(KEY_SAVED, null))
        val address = p.getString(KEY_ADDRESS, null) ?: return list
        val current = list.firstOrNull { it.address.equals(address, ignoreCase = true) } ?: currentEntry(context) ?: return list
        return listOf(current) + list.filterNot { it.address.equals(address, ignoreCase = true) }
    }

    /** Removes a watch that is not in use from the list (its steps stay). */
    fun forget(context: Context, address: String) {
        val p = prefs(context)
        if (p.getString(KEY_ADDRESS, null).equals(address, ignoreCase = true)) return
        val list = parseSaved(p.getString(KEY_SAVED, null)).filterNot { it.address.equals(address, ignoreCase = true) }
        p.edit { putString(KEY_SAVED, encodeSaved(list)) }
    }

    /** Switches to a saved watch: its name, family and key come back with it. */
    fun use(context: Context, band: SavedBand) = setDevice(context, band.address, band.name, band.family)

    /** Name of the watch in use, as it is stored with its step hours. */
    fun deviceLabel(context: Context): String = currentEntry(context)?.label ?: ""

    private fun currentEntry(context: Context): SavedBand? {
        val p = prefs(context)
        val address = p.getString(KEY_ADDRESS, null) ?: return null
        val name = p.getString(KEY_NAME, null)
        val family = p.getString(KEY_FAMILY, null)?.let { f -> BandFamily.entries.firstOrNull { it.name == f } }
        val entry = SavedBand(address, name, family, null)
        // Only a watch that needs a key owns the stored one.
        val key = p.getString(KEY_SECRET, null)?.takeIf { entry.model?.needsKey != false }
        return SavedBand(address, name, family, key)
    }

    private fun rememberCurrent(context: Context) {
        val current = currentEntry(context) ?: return
        val p = prefs(context)
        val old = parseSaved(p.getString(KEY_SAVED, null))
        val kept = old.firstOrNull { it.address.equals(current.address, ignoreCase = true) }
        val entry = SavedBand(current.address, current.name ?: kept?.name, current.family ?: kept?.family, current.key ?: kept?.key)
        val list = listOf(entry) + old.filterNot { it.address.equals(current.address, ignoreCase = true) }
        p.edit { putString(KEY_SAVED, encodeSaved(list)) }
    }

    private fun parseSaved(text: String?): List<SavedBand> {
        if (text.isNullOrEmpty()) return emptyList()
        return runCatching {
            val array = JSONArray(text)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                SavedBand(
                    o.getString("address"),
                    o.optString("name").takeIf { o.has("name") },
                    o.optString("family").takeIf { o.has("family") }?.let { f -> BandFamily.entries.firstOrNull { it.name == f } },
                    o.optString("key").takeIf { o.has("key") },
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeSaved(list: List<SavedBand>): String {
        val array = JSONArray()
        for (band in list) {
            val o = JSONObject().put("address", band.address)
            band.name?.let { o.put("name", it) }
            band.family?.let { o.put("family", it.name) }
            band.key?.let { o.put("key", it) }
            array.put(o)
        }
        return array.toString()
    }

    suspend fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit {
            putBoolean(KEY_ENABLED, enabled)
            remove(KEY_NEXT_APP)
            remove(KEY_NEXT_JOB)
        }
        if (enabled) {
            if (WearableSteps.isEnabled(context)) WearableSteps.setEnabled(context, false)
            remerge(context)
        } else {
            StepRepository.get(context).clearBandDays()
        }
        BandLive.refresh(context)
    }

    suspend fun sync(context: Context, source: ReadSource, force: Boolean = false): BandResult? {
        val p = prefs(context)
        val address = p.getString(KEY_ADDRESS, null) ?: return null
        val model = model(context)
        val secret = p.getString(KEY_SECRET, null)?.let { XiaomiCrypto.parseKey(it) }
        if (secret == null && model?.needsKey != false) return null
        val foreground = source == ReadSource.App
        val now = System.currentTimeMillis()
        if (!force && now < p.getLong(if (foreground) KEY_NEXT_APP else KEY_NEXT_JOB, 0L)) return null
        if (!granted(context, CONNECT_PERMISSIONS)) return record(context, source, BandResult.NoPermission)
        if (BandLive.isRunning) return BandLive.syncNow(foreground)
        if (!running.tryLock()) return null
        return try {
            p.edit(commit = true) {
                putLong(KEY_NEXT_APP, now + APP_INTERVAL_MS)
                putLong(KEY_NEXT_JOB, now + JOB_INTERVAL_MS)
            }
            val saver = BandSaver(context)
            val save = saver::save
            val name = p.getString(KEY_NAME, null)
            val result: BandResult
            val summary: String
            if (model?.family == BandFamily.WearFit) {
                // Earlier test builds read the watch's totals one hour off: read the last week again, and once
                // that worked, drop their leftover rows.
                val cleaned = p.getBoolean(KEY_WEARFIT_CLEANED, false)
                // The watch sends running day totals, so always read from the start of a day, and read
                // yesterday again so its last hours are complete.
                val today = LocalDate.now()
                val since = p.getString(KEY_WEARFIT_SINCE, null)?.takeIf { cleaned }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    ?: today.minusDays(HUAMI_FIRST_DAYS)
                if (!p.getBoolean(KEY_WEARFIT_OWN_FILE, false)) {
                    // Hours stored under the shared id of the first builds become this watch's.
                    StepRepository.get(context).moveBandFile(WearFitBand.OLD_FILE_ID, WearFitBand.fileId(address))
                    p.edit { putBoolean(KEY_WEARFIT_OWN_FILE, true) }
                }
                var liveSummary = ""
                val live = WearFitLive.use { band ->
                    band.history(since.atStartOfDay(), save).also {
                        liveSummary = band.summary
                        Log.i(XiaomiBand.TAG, "wearfit live sync: $it $liveSummary")
                    }
                }
                val band = WearFitBand(context, address)
                // A link that dropped just now fails the read: connect once instead.
                result = if (live == BandResult.Ok) live else band.sync(since.atStartOfDay(), save)
                if (result == BandResult.Ok) {
                    if (!cleaned) {
                        StepRepository.get(context).dropOldWearFitHours()
                        p.edit { putBoolean(KEY_WEARFIT_CLEANED, true) }
                    }
                    p.edit { putString(KEY_WEARFIT_SINCE, today.minusDays(1).toString()) }
                }
                summary = if (live == BandResult.Ok) liveSummary else band.summary
            } else if (secret == null) {
                return record(context, source, BandResult.AuthFailed)
            } else if (model?.family == BandFamily.Huami) {
                val since = p.getLong(KEY_HUAMI_SINCE, 0L).takeIf { it > 0L }
                    ?: LocalDate.now().minusDays(HUAMI_FIRST_DAYS).atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
                val band = HuamiBand(context, address, model, secret, since)
                result = band.sync(save)
                if (band.nextSince != since) p.edit { putLong(KEY_HUAMI_SINCE, band.nextSince) }
                summary = band.summary
            } else {
                val band = XiaomiBand(context, address, name, secret)
                result = band.sync(save)
                summary = band.fileSummary
            }
            finish(context, source, result, saver.files, summary)
        } finally {
            running.unlock()
        }
    }

    /** Runs [block] while no sync holds the watch: one Bluetooth link to it at a time. */
    suspend fun <T> withLink(block: suspend () -> T): T = running.withLock { block() }

    /** True when the saved band takes watch faces over the older Huami protocol (Mi Band 6). */
    fun takesHuamiFaces(context: Context): Boolean = model(context)?.huamiFaces == true

    /** Sends a watch face file to the saved Mi Band 6; a running sync finishes first. */
    suspend fun uploadHuamiFace(context: Context, bytes: ByteArray, onProgress: (Int) -> Unit): HuamiFaceUpload.Outcome {
        val (address, _, secret) = device(context) ?: return HuamiFaceUpload.Outcome.NotReached
        val model = model(context)?.takeIf { it.huamiFaces } ?: return HuamiFaceUpload.Outcome.NotReached
        if (!granted(context, CONNECT_PERMISSIONS)) return HuamiFaceUpload.Outcome.NotReached
        return running.withLock {
            val band = HuamiBand(context, address, model, secret, 0L)
            val result = band.uploadFace(bytes, onProgress)
            when {
                result == BandResult.Ok -> HuamiFaceUpload.Outcome.Done
                band.faceFailure == HuamiFaceUpload.Failure.NoSpace -> HuamiFaceUpload.Outcome.NoSpace
                band.faceFailure == HuamiFaceUpload.Failure.LowBattery -> HuamiFaceUpload.Outcome.LowBattery
                band.faceFailure != null -> HuamiFaceUpload.Outcome.Refused
                else -> HuamiFaceUpload.Outcome.NotReached
            }
        }
    }

    /** The saved band's model; null for an unknown Xiaomi name. */
    fun model(context: Context): BandModel? {
        val p = prefs(context)
        return BandModels.find(p.getString(KEY_NAME, null))
            ?: BandModels.GENERIC_HUAMI.takeIf { p.getString(KEY_FAMILY, null) == BandFamily.Huami.name }
    }

    /** Address, name and key of the saved band, when it is complete. */
    fun device(context: Context): Triple<String, String?, ByteArray>? {
        val p = prefs(context)
        val address = p.getString(KEY_ADDRESS, null) ?: return null
        val secret = p.getString(KEY_SECRET, null)?.let { XiaomiCrypto.parseKey(it) } ?: return null
        return Triple(address, p.getString(KEY_NAME, null), secret)
    }

    /** Stores what one sync brought: band hours, health samples and sleep. */
    class BandSaver(private val context: Context) {
        private val device = deviceLabel(context)
        var files = 0
            private set

        suspend fun save(file: BandFile): Boolean {
            val sleep = file.sleep
            if (sleep != null) {
                BandHealth.saveSleep(context, sleep)
                BandHealth.saveMinutes(context, sleep.samples)
            } else if (file.samplesOnly) {
                BandHealth.saveMinutes(context, file.minutes)
            } else {
                val range = file.replaceRange
                if (range != null) {
                    StepRepository.get(context).replaceBandHours(file.source.epochSeconds, range, hourly(file), device)
                } else {
                    StepRepository.get(context).saveBandHours(file.source.epochSeconds, hourly(file), device)
                }
                if (!file.hourlyOnly) {
                    StepRepository.get(context).saveBandMinutes(file.minutes.filter { it.worn }.map { it.epochSeconds to it.steps })
                }
                BandHealth.saveMinutes(context, file.minutes)
            }
            files++
            return !(file.samplesOnly && file.minutes.isEmpty())
        }

        fun reset() {
            files = 0
        }
    }

    suspend fun finish(context: Context, source: ReadSource, result: BandResult, files: Int, summary: String): BandResult {
        if (isEnabled(context) && files > 0) remerge(context)
        if (result == BandResult.Ok) prefs(context).edit { putLong(KEY_LAST_SYNC, System.currentTimeMillis()) }
        return record(context, source, result, files, summary)
    }

    suspend fun remerge(context: Context) {
        val from = LocalDate.now().minusDays(MERGE_DAYS)
        val days = StepSources.bandDays(context, from)
        if (days.isEmpty()) return
        StepRepository.get(context).replaceBandDays(days)
    }

    private fun hourly(file: BandFile): Map<LocalDateTime, Long> {
        val zone = ZoneId.systemDefault()
        val hours = HashMap<LocalDateTime, Long>()
        for (minute in file.minutes) {
            if (!minute.worn) continue
            val hour = Instant.ofEpochSecond(minute.epochSeconds).atZone(zone).toLocalDateTime().truncatedTo(ChronoUnit.HOURS)
            hours[hour] = (hours[hour] ?: 0L) + minute.steps
        }
        return hours
    }

    private fun record(context: Context, source: ReadSource, result: BandResult, files: Int = 0, summary: String = ""): BandResult {
        prefs(context).edit { putString(KEY_LAST_RESULT, result.name) }
        val text = if (result == BandResult.Ok) {
            context.getString(R.string.log_band_synced, files) + if (summary.isEmpty()) "" else " ($summary)"
        } else {
            context.getString(R.string.log_band_failed, context.getString(resultText(result)))
        }
        ReadingLog.get(context).note(source, text)
        return result
    }

    fun resultText(result: BandResult): Int = when (result) {
        BandResult.Ok -> R.string.band_result_ok
        BandResult.BluetoothOff -> R.string.band_result_bluetooth_off
        BandResult.NoPermission -> R.string.band_result_permission
        BandResult.ConnectFailed -> R.string.band_result_connect
        BandResult.Unsupported -> R.string.band_result_unsupported
        BandResult.AuthFailed -> R.string.band_result_auth
        BandResult.Timeout -> R.string.band_result_timeout
    }

    private fun prefs(context: Context) = context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
}

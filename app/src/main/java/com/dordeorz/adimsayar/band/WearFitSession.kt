package com.dordeorz.adimsayar.band

import java.time.LocalDateTime
import java.time.ZoneId

/**
 * WearFit protocol (WearFit Pro watches such as the HK series, and the Makibes HR3), ported from
 * Gadgetbridge's MakibesHR3 support. Commands are `ab 00 [len] ff [cmd] 80 [args]`, reports come back
 * in the same frame. Only the fitness history request is ever sent: no settings, clock or firmware commands.
 */
class WearFitSession(private val zone: ZoneId = ZoneId.systemDefault(), private val now: () -> LocalDateTime = { LocalDateTime.now(zone) }) {

    /** Step value per watch hour (start of the hour), as the watch sends it. */
    private val stepSamples = sortedMapOf<LocalDateTime, Int>()
    /** Heart rate per minute (epoch seconds), so a report sent twice counts once. */
    private val heartSamples = sortedMapOf<Long, BandMinute>()

    /** Today's total from the fitness report, if one arrived. */
    var todayTotal: Int? = null
        private set
    var reports: Int = 0
        private set

    /** Battery percent and charging flag from the watch's battery report (it sends one on connect). */
    var battery: Int? = null
        private set
    var charging: Boolean? = null
        private set

    fun request(since: LocalDateTime): ByteArray {
        val year = (since.year - 2000).coerceIn(0, 255)
        return frame(
            CMD_REQUEST_FITNESS,
            byteArrayOf(
                0, year.toByte(), since.monthValue.toByte(), since.dayOfMonth.toByte(), since.hour.toByte(), since.minute.toByte(),
                year.toByte(), since.monthValue.toByte(), since.dayOfMonth.toByte(), since.hour.toByte(), since.minute.toByte(),
            ),
        )
    }

    fun onReport(value: ByteArray) {
        if (value.size < 6 || value[0] != HEADER) return
        reports++
        val args = value.copyOfRange(6, value.size)
        val group = value[4]
        val sub = value[5]
        if (group == RPRT_BATTERY) {
            if (args.size >= 2 && u(args[1]) in 0..100) {
                battery = u(args[1])
                charging = args[0].toInt() == 1
            }
            return
        }
        if (group != CMD_REQUEST_FITNESS) return
        when (sub) {
            SUB_FITNESS -> if (args.size >= 3) todayTotal = u(args[1]) * 0x100 + u(args[2])
            SUB_STEPS -> if (args.size >= 7) {
                val hour = time(args, 0) ?: return
                stepSamples[hour] = u(args[5]) * 0x100 + u(args[6])
            }
            SUB_HEART -> if (args.size >= 6) {
                val time = time(args, 0, withMinute = true) ?: return
                val heart = u(args[5])
                if (heart in 30..220) {
                    val epoch = time.atZone(zone).toEpochSecond()
                    heartSamples[epoch] = BandMinute(epoch, 0, heart)
                }
            }
        }
    }

    /**
     * Steps per hour. Each value is the day's running total at the start of its hour, as an HK10 Pro Max
     * sends it: 15 Dec 13:00 = 491, … 23:00 = 7142, and 16 Dec 00:00 = 7142 again, which closes the 15th
     * (the count starts from 0 right after it). So an hour's steps are the next value minus its own, and
     * the 00:00 value closes the day before. A value below the one before means the total started again.
     * Today's total from the fitness report tops up the current hour, so the count is live.
     */
    fun hours(): Map<LocalDateTime, Long> {
        val result = HashMap<LocalDateTime, Long>()
        fun add(hour: LocalDateTime, steps: Int) {
            if (steps > 0) result[hour] = (result[hour] ?: 0L) + steps
        }
        var previous: Pair<LocalDateTime, Int>? = null
        for ((time, value) in stepSamples) {
            val last = previous
            val midnight = time.hour == 0
            when {
                // The first value of a day with no point before it: counted from midnight, in the hour before it.
                last == null || last.first.toLocalDate() != time.toLocalDate() && !(midnight && last.first.toLocalDate() == time.toLocalDate().minusDays(1)) ->
                    if (!midnight) add(time.minusHours(1), value)
                else -> add(last.first, if (value >= last.second) value - last.second else value)
            }
            previous = time to if (midnight) 0 else value
        }
        val total = todayTotal ?: return result
        val current = now().withMinute(0).withSecond(0).withNano(0)
        val today = current.toLocalDate()
        val counted = result.filterKeys { it.toLocalDate() == today }.values.sum()
        if (total > counted) result[current] = (result[current] ?: 0L) + total - counted
        return result
    }

    fun minutes(): List<BandMinute> {
        val steps = hours().map { (hour, steps) -> BandMinute(hour.atZone(zone).toEpochSecond(), steps.toInt(), 0) }
        return (steps + heartSamples.values).sortedBy { it.epochSeconds }
    }

    /**
     * The hours (epoch seconds, end exclusive) the step reports cover, so only those are replaced: a sync cut
     * short or with heart samples only keeps the hours it did not read. Null when no step report came.
     */
    fun stepRange(): LongRange? {
        val firstSample = stepSamples.keys.firstOrNull() ?: return null
        // A first value that is not at midnight is credited to the hour before it (see hours()).
        val first = if (firstSample.hour == 0) firstSample else firstSample.minusHours(1)
        // Up to the newest sample's hour, which only gets a value once a later sample (or today's total) closes it.
        val end = maxOf(hours().keys.maxOrNull()?.plusHours(1) ?: first, stepSamples.lastKey())
        if (!end.isAfter(first)) return null
        return first.atZone(zone).toEpochSecond() until end.atZone(zone).toEpochSecond()
    }

    val hasData: Boolean get() = stepSamples.isNotEmpty() || heartSamples.isNotEmpty() || (todayTotal ?: 0) > 0

    val summary: String get() = "${stepSamples.size} h, ${heartSamples.size} hr, today ${todayTotal ?: "-"}"

    private fun time(args: ByteArray, at: Int, withMinute: Boolean = false): LocalDateTime? = runCatching {
        LocalDateTime.of(u(args[at]) + 2000, u(args[at + 1]), u(args[at + 2]), u(args[at + 3]), if (withMinute) u(args[at + 4]) else 0)
    }.getOrNull()

    companion object {
        const val HEADER: Byte = 0xab.toByte()
        const val CMD_REQUEST_FITNESS: Byte = 0x51
        const val SUB_FITNESS: Byte = 0x08
        const val SUB_HEART: Byte = 0x11
        const val SUB_STEPS: Byte = 0x20
        const val RPRT_BATTERY: Byte = 0x91.toByte()

        private fun u(b: Byte) = b.toInt() and 0xff

        fun frame(command: Byte, args: ByteArray): ByteArray =
            byteArrayOf(HEADER, 0, (args.size + 3).toByte(), 0xff.toByte(), command, 0x80.toByte()) + args
    }
}

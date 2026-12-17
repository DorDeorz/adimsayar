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
    /** Hourly health readings per minute (epoch seconds), so a report sent twice counts once. */
    private val readings = sortedMapOf<Long, Reading>()

    private class Reading(var heart: Int = 0, var spo2: Int = 0, var systolic: Int = 0, var diastolic: Int = 0)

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
                val heart = u(args[5])
                if (heart in 30..220) reading(args)?.heart = heart
            }
            // Seen on an HK10 Pro Max (17 Dec 2026): `51 12 1a0c1009 01 61 61` = SpO2 97 %, the value twice.
            SUB_OXYGEN -> if (args.size >= 6) {
                val spo2 = u(args[5])
                if (spo2 in 70..100) reading(args)?.spo2 = spo2
            }
            // `51 14 1a0c100a 00 6a 44` = 106/68 mmHg.
            SUB_PRESSURE -> if (args.size >= 7) {
                val systolic = u(args[5])
                val diastolic = u(args[6])
                if (systolic in 70..250 && diastolic in 40..150 && diastolic < systolic) {
                    reading(args)?.let {
                        it.systolic = systolic
                        it.diastolic = diastolic
                    }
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
        val health = readings.map { (epoch, r) -> BandMinute(epoch, 0, r.heart, r.spo2, 0, r.systolic, r.diastolic) }
        return (steps + health).sortedBy { it.epochSeconds }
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

    val hasData: Boolean get() = stepSamples.isNotEmpty() || readings.isNotEmpty() || (todayTotal ?: 0) > 0

    val summary: String get() =
        "${stepSamples.size} h, ${readings.values.count { it.heart > 0 }} hr, ${readings.values.count { it.spo2 > 0 }} spo2, " +
            "${readings.values.count { it.systolic > 0 }} bp, today ${todayTotal ?: "-"}, battery ${battery ?: "-"}"

    private fun reading(args: ByteArray): Reading? {
        val time = time(args, 0, withMinute = true) ?: return null
        return readings.getOrPut(time.atZone(zone).toEpochSecond()) { Reading() }
    }

    private fun time(args: ByteArray, at: Int, withMinute: Boolean = false): LocalDateTime? = runCatching {
        LocalDateTime.of(u(args[at]) + 2000, u(args[at + 1]), u(args[at + 2]), u(args[at + 3]), if (withMinute) u(args[at + 4]) else 0)
    }.getOrNull()

    companion object {
        const val HEADER: Byte = 0xab.toByte()
        const val CMD_REQUEST_FITNESS: Byte = 0x51
        const val SUB_FITNESS: Byte = 0x08
        const val SUB_HEART: Byte = 0x11
        const val SUB_STEPS: Byte = 0x20
        const val SUB_OXYGEN: Byte = 0x12
        const val SUB_PRESSURE: Byte = 0x14
        const val RPRT_BATTERY: Byte = 0x91.toByte()

        private fun u(b: Byte) = b.toInt() and 0xff

        const val CMD_NOTIFICATION: Byte = 0x72
        const val SOURCE_CALL: Byte = 0x01
        const val SOURCE_CALL_END: Byte = 0x02
        const val SOURCE_MESSAGE: Byte = 0x03
        private const val SEGMENT = 20
        private const val MAX_TEXT = 120

        /** The watch's icon for an app's notification (Gadgetbridge MakibesHR3 sources). */
        fun source(packageName: String): Byte = when {
            packageName.startsWith("com.whatsapp") -> 0x0a
            packageName.startsWith("com.facebook") -> 0x10
            packageName == "com.twitter.android" -> 0x0f
            packageName == "jp.naver.line.android" -> 0x0e
            packageName == "com.tencent.mm" -> 0x09
            packageName == "com.kakao.talk" -> 0x14
            else -> SOURCE_MESSAGE
        }

        /**
         * A notification as the watch takes it: `72 [source] 02 [text]`, written in pieces of 20 bytes where
         * every piece after the first starts with its index (Gadgetbridge's writeSafe). The watch shows only
         * ASCII here, so Turkish letters become their plain forms and other letters are left out.
         */
        fun notification(source: Byte, text: String): List<ByteArray> {
            val ascii = plain(text).take(MAX_TEXT).toByteArray(Charsets.US_ASCII)
            val data = frame(CMD_NOTIFICATION, byteArrayOf(source, 0x02) + ascii)
            val pieces = ArrayList<ByteArray>()
            val indexed = ArrayList<Byte>()
            var index = 0
            for ((i, b) in data.withIndex()) {
                if (i != 0 && indexed.size % SEGMENT == 0) indexed += (index++).toByte()
                indexed += b
            }
            var start = 0
            while (start < indexed.size) {
                val end = minOf(indexed.size, start + SEGMENT)
                pieces += indexed.subList(start, end).toByteArray()
                start = end
            }
            return pieces
        }

        private val PLAIN = mapOf(
            'ı' to "i", 'İ' to "I", 'ş' to "s", 'Ş' to "S", 'ğ' to "g", 'Ğ' to "G",
            'ü' to "u", 'Ü' to "U", 'ö' to "o", 'Ö' to "O", 'ç' to "c", 'Ç' to "C",
            '\n' to " ", '\t' to " ", '’' to "'", '“' to "\"", '”' to "\"",
        )

        fun plain(text: String): String {
            val out = StringBuilder()
            for (c in text) {
                val mapped = PLAIN[c]
                when {
                    mapped != null -> out.append(mapped)
                    c.code in 0x20..0x7e -> out.append(c)
                    else -> {
                        val base = java.text.Normalizer.normalize(c.toString(), java.text.Normalizer.Form.NFD).firstOrNull { it.code in 0x20..0x7e }
                        if (base != null) out.append(base)
                    }
                }
            }
            return out.toString().replace(Regex(" {2,}"), " ").trim()
        }

        fun frame(command: Byte, args: ByteArray): ByteArray =
            byteArrayOf(HEADER, 0, (args.size + 3).toByte(), 0xff.toByte(), command, 0x80.toByte()) + args
    }
}

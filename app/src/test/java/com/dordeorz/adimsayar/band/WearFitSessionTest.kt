package com.dordeorz.adimsayar.band

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class WearFitSessionTest {

    private val zone = ZoneId.of("Europe/Istanbul")
    private val now = LocalDateTime.of(2026, 10, 25, 14, 20)

    private fun session() = WearFitSession(zone) { now }

    private fun hex(text: String) = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private fun steps(day: Int, hour: Int, steps: Int) =
        bytes(0xab, 0, 17, 0xff, 0x51, 0x20, 26, 10, day, hour, 0, steps shr 8, steps and 0xff, 0, 0, 3, 0, 0, 0, 0)

    private fun total(steps: Int) = bytes(0xab, 0, 14, 0xff, 0x51, 0x08, 0, steps shr 8, steps and 0xff, 0, 0, 1, 0, 0, 0, 0, 0)

    @Test
    fun buildsHistoryRequest() {
        val request = session().request(LocalDateTime.of(2026, 10, 18, 0, 0))
        assertArrayEquals(bytes(0xab, 0, 14, 0xff, 0x51, 0x80, 0, 26, 10, 18, 0, 0, 26, 10, 18, 0, 0), request)
    }

    @Test
    fun runningTotalsAtHourStartsBecomeHourlySteps() {
        val s = session()
        s.onReport(steps(24, 0, 0))
        s.onReport(steps(24, 9, 0))
        s.onReport(steps(24, 10, 500))
        s.onReport(steps(24, 11, 1500))
        s.onReport(steps(25, 0, 4000))
        val hours = s.hours()
        assertEquals(500L, hours[LocalDateTime.of(2026, 10, 24, 9, 0)])
        assertEquals(1000L, hours[LocalDateTime.of(2026, 10, 24, 10, 0)])
        // 11:00 to midnight: the 00:00 value of the 25th closes the 24th.
        assertEquals(2500L, hours[LocalDateTime.of(2026, 10, 24, 11, 0)])
        assertEquals(4000L, hours.values.sum())
    }

    @Test
    fun totalThatStartsAgainIsNotSummedUp() {
        val s = session()
        s.onReport(steps(24, 0, 0))
        s.onReport(steps(24, 9, 3000))
        s.onReport(steps(24, 10, 5000))
        s.onReport(steps(24, 11, 200))
        s.onReport(steps(24, 12, 900))
        assertEquals(3000L + 2000L + 200L + 700L, s.hours().values.sum())
    }

    @Test
    fun todayTotalTopsUpCurrentHour() {
        val s = session()
        s.onReport(steps(25, 0, 0))
        s.onReport(steps(25, 9, 0))
        s.onReport(steps(25, 10, 300))
        s.onReport(steps(25, 12, 1300))
        s.onReport(total(2000))
        val hours = s.hours()
        assertEquals(300L, hours[LocalDateTime.of(2026, 10, 25, 9, 0)])
        assertEquals(1000L, hours[LocalDateTime.of(2026, 10, 25, 10, 0)])
        assertEquals(700L, hours[LocalDateTime.of(2026, 10, 25, 14, 0)])
        assertEquals(2000L, hours.filterKeys { it.toLocalDate().dayOfMonth == 25 }.values.sum())
    }

    @Test
    fun realHk10DaysBecomeHourlySteps() {
        // 15–17 Dec 2026 as an HK10 Pro Max sent them; the 15th closes at 7142, the 16th at 5789.
        val s = WearFitSession(zone) { LocalDateTime.of(2026, 12, 17, 2, 45) }
        val zero = "000000000000000000000000000000000000"
        val lines = ArrayList<String>()
        (0..12).forEach { lines += "ab0019ff51201a0c0f%02x".format(it) + zero }
        lines += listOf(
            "ab0019ff51201a0c0f0d0001eb000010000000000000000000000001",
            "ab0019ff51201a0c0f0e00056200002f000000000000000000000202",
            "ab0019ff51201a0c0f0f00089e00004b000000000000000000000203",
            "ab0019ff51201a0c0f10000c11000069000000000000000000000304",
            "ab0019ff51201a0c0f11000f96000088000000000000000000000405",
            "ab0019ff51201a0c0f1200116b000098000000000000000000000506",
            "ab0019ff51201a0c0f13001a4d0000e6000000000000000000000907",
            "ab0019ff51201a0c0f14001b630000f0000000000000000000000908",
            "ab0019ff51201a0c0f15001be60000f5000000000000000000000909",
            "ab0019ff51201a0c0f16001be60000f5000000000000000000000909",
            "ab0019ff51201a0c0f17001be60000f5000000000000000000000909",
            "ab0019ff51201a0c1000001be6000000000000000000000000000a0a",
        )
        (1..9).forEach { lines += "ab0019ff51201a0c10%02x".format(it) + zero }
        lines += listOf(
            "ab0019ff51201a0c100a00012700000a000000000000000000000001",
            "ab0019ff51201a0c100b0003ef000022000000000000000000000102",
            "ab0019ff51201a0c100c0003ef000022000000000000000000000102",
            "ab0019ff51201a0c100d00047a000027000000000000000000000103",
            "ab0019ff51201a0c100e000c3e00006b000000000000000000000204",
            "ab0019ff51201a0c100f000ef7000083000000000000000000000205",
            "ab0019ff51201a0c101000144a0000b2000000000000000000000806",
            "ab0019ff51201a0c10110015fd0000c1000000000000000000000907",
        )
        (0x12..0x17).forEach { lines += "ab0019ff51201a0c10%02x0015fd0000c1000000000000000000000907".format(it) }
        lines += listOf(
            "ab0019ff51201a0c110000169d000000000000000000000000000a08",
            "ab0019ff51201a0c1101" + zero,
            "ab0019ff51201a0c1102000010000000000000000000000000000000",
        )
        lines.forEach { s.onReport(hex(it)) }
        s.onReport(total(16))
        val hours = s.hours()
        fun day(d: Int) = hours.filterKeys { it.toLocalDate().dayOfMonth == d }.values.sum()
        assertEquals(7142L, day(15))
        assertEquals(5789L, day(16))
        assertEquals(16L, day(17))
        assertEquals(491L, hours[LocalDateTime.of(2026, 12, 15, 12, 0)])
        assertEquals(160L, hours[LocalDateTime.of(2026, 12, 16, 23, 0)])
        assertNull(hours[LocalDateTime.of(2026, 12, 16, 0, 0)])
    }

    @Test
    fun heartSamplesBecomeMinutes() {
        val s = session()
        s.onReport(bytes(0xab, 0, 9, 0xff, 0x51, 0x11, 26, 10, 25, 8, 30, 72))
        s.onReport(bytes(0xab, 0, 9, 0xff, 0x51, 0x11, 26, 10, 25, 8, 40, 0xff))
        val minutes = s.minutes()
        assertEquals(1, minutes.size)
        assertEquals(72, minutes[0].heartRate)
        assertEquals(LocalDateTime.of(2026, 10, 25, 8, 30).atZone(zone).toEpochSecond(), minutes[0].epochSeconds)
        assertTrue(s.hasData)
    }

    @Test
    fun ignoresOtherReports() {
        val s = session()
        s.onReport(bytes(0xab, 0, 5, 0xff, 0x91, 0x80, 0, 80))
        s.onReport(bytes(0x01, 0x02))
        assertTrue(s.hours().isEmpty())
        assertEquals(1, s.reports)
    }

    @Test
    fun realOxygenAndPressureReports() {
        // As an HK10 Pro Max sent them on 17 Dec 2026, with the heart rate of the same hour.
        val s = WearFitSession(zone) { LocalDateTime.of(2026, 12, 17, 15, 0) }
        listOf(
            "ab000aff51111a0c110a004e00",
            "ab000aff51121a0c110a006161",
            "ab000aff51141a0c110a006443",
            "ab000aff510b1a0c110a002e2e",
        ).forEach { s.onReport(hex(it)) }
        val minutes = s.minutes()
        assertEquals(1, minutes.size)
        val m = minutes[0]
        assertEquals(LocalDateTime.of(2026, 12, 17, 10, 0).atZone(zone).toEpochSecond(), m.epochSeconds)
        assertEquals(78, m.heartRate)
        assertEquals(97, m.spo2)
        assertEquals(100, m.systolic)
        assertEquals(67, m.diastolic)
        assertEquals(0, m.steps)
    }

    @Test
    fun shortNotificationIsOnePiece() {
        val pieces = WearFitSession.notification(0x03, "Ali: Selam")
        assertEquals(1, pieces.size)
        assertArrayEquals(bytes(0xab, 0, 15, 0xff, 0x72, 0x80, 0x03, 0x02) + "Ali: Selam".toByteArray(), pieces[0])
    }

    @Test
    fun longNotificationIsSplitWithIndexes() {
        val text = "Gunaydin, bugun hava cok guzel"
        val pieces = WearFitSession.notification(0x0a, text)
        val data = bytes(0xab, 0, text.length + 5, 0xff, 0x72, 0x80, 0x0a, 0x02) + text.toByteArray()
        assertEquals(2, pieces.size)
        assertEquals(20, pieces[0].size)
        assertArrayEquals(data.copyOfRange(0, 20), pieces[0])
        // The second piece starts with its index.
        assertEquals(0, pieces[1][0].toInt())
        assertArrayEquals(data.copyOfRange(20, data.size), pieces[1].copyOfRange(1, pieces[1].size))
    }

    @Test
    fun turkishLettersBecomePlain() {
        assertEquals("Gunaydin, cicek sogus", WearFitSession.plain("Günaydın, çiçek soğuş"))
        assertEquals("Selam", WearFitSession.plain("Selam 👋"))
        assertEquals("a b", WearFitSession.plain("a\tb"))
    }

    @Test
    fun eachWatchHasItsOwnSmallFileId() {
        val a = WearFitBand.fileId("C9:01:00:0A:E9:03")
        val b = WearFitBand.fileId("C9:01:00:0A:E9:04")
        assertTrue(a != b)
        assertEquals(a, WearFitBand.fileId("c9:01:00:0a:e9:03"))
        // Far below the epoch-second ids of band day files, and never the shared id of the first builds.
        assertTrue(a in 2L..65_537L && b in 2L..65_537L)
    }

    @Test
    fun emptyNotificationTextIsNothing() {
        assertEquals("", WearFitSession.plain("👋 ✨"))
    }

    @Test
    fun batteryReportGivesLevel() {
        val s = session()
        s.onReport(bytes(0xab, 0, 5, 0xff, 0x91, 0x80, 0, 80))
        assertEquals(80, s.battery)
        assertEquals(false, s.charging)
        s.onReport(bytes(0xab, 0, 5, 0xff, 0x91, 0x80, 1, 60))
        assertEquals(60, s.battery)
        assertEquals(true, s.charging)
    }

    @Test
    fun repeatedHeartReportCountsOnce() {
        val s = session()
        val heart = bytes(0xab, 0, 9, 0xff, 0x51, 0x11, 26, 10, 25, 9, 30, 72)
        s.onReport(heart)
        s.onReport(heart)
        assertEquals(1, s.minutes().count { it.heartRate == 72 })
    }

    @Test
    fun lowercaseHkNameIsWearFit() {
        assertEquals(BandFamily.WearFit, BandModels.find("hk10 pro max")?.family)
    }

    @Test
    fun callingPartOfTheWatchIsNotListed() {
        assertEquals(BandFamily.WearFit, BandModels.find("HK10 PRO MAX+")?.family)
        assertNull(BandModels.find("HK10 PRO MAX+ Call"))
        assertNull(BandModels.find("HKCall"))
    }

    @Test
    fun stepRangeCoversOnlyTheHoursRead() {
        val s = session()
        assertNull(s.stepRange())
        s.onReport(bytes(0xab, 0, 9, 0xff, 0x51, 0x11, 26, 10, 25, 8, 30, 72))
        assertNull(s.stepRange())
        s.onReport(steps(24, 0, 0))
        s.onReport(steps(24, 10, 500))
        val range = s.stepRange()!!
        assertEquals(LocalDateTime.of(2026, 10, 24, 0, 0).atZone(zone).toEpochSecond(), range.first)
        // 10:00 has no value yet (no later sample closes it), so it is left alone.
        assertEquals(LocalDateTime.of(2026, 10, 24, 10, 0).atZone(zone).toEpochSecond(), range.last + 1)
    }

    @Test
    fun stepRangeIncludesTheHourCreditedBeforeALateFirstValue() {
        val s = session()
        s.onReport(steps(24, 10, 500))
        s.onReport(steps(24, 11, 800))
        assertEquals(LocalDateTime.of(2026, 10, 24, 9, 0).atZone(zone).toEpochSecond(), s.stepRange()!!.first)
    }
}

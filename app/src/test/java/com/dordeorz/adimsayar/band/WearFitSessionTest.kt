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
    fun runningDayTotalsBecomeHourlySteps() {
        val s = session()
        s.onReport(steps(24, 9, 500))
        s.onReport(steps(24, 10, 1500))
        s.onReport(steps(24, 18, 4000))
        val hours = s.hours()
        assertEquals(500L, hours[LocalDateTime.of(2026, 10, 24, 9, 0)])
        assertEquals(1000L, hours[LocalDateTime.of(2026, 10, 24, 10, 0)])
        assertEquals(2500L, hours[LocalDateTime.of(2026, 10, 24, 18, 0)])
    }

    @Test
    fun fallingValuesAreReadAsPerHourCounts() {
        val s = session()
        s.onReport(steps(24, 9, 800))
        s.onReport(steps(24, 10, 200))
        val hours = s.hours()
        assertEquals(800L, hours[LocalDateTime.of(2026, 10, 24, 9, 0)])
        assertEquals(200L, hours[LocalDateTime.of(2026, 10, 24, 10, 0)])
    }

    @Test
    fun todayTotalTopsUpCurrentHour() {
        val s = session()
        s.onReport(steps(25, 9, 300))
        s.onReport(steps(25, 11, 1300))
        s.onReport(total(2000))
        val hours = s.hours()
        assertEquals(300L, hours[LocalDateTime.of(2026, 10, 25, 9, 0)])
        assertEquals(1000L, hours[LocalDateTime.of(2026, 10, 25, 11, 0)])
        assertEquals(700L, hours[LocalDateTime.of(2026, 10, 25, 14, 0)])
    }

    @Test
    fun realHk10DayBecomesHourlySteps() {
        // 15 Dec 2026 as an HK10 Pro Max sent it (13:00–23:00); the day ends at 7142.
        val s = WearFitSession(zone) { LocalDateTime.of(2026, 12, 17, 2, 45) }
        listOf(
            "ab0019ff51201a0c0f0c00000000000000000000000000000000000000",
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
        ).forEach { s.onReport(hex(it)) }
        val hours = s.hours()
        assertEquals(7142L, hours.values.sum())
        assertEquals(491L, hours[LocalDateTime.of(2026, 12, 15, 13, 0)])
        assertEquals(887L, hours[LocalDateTime.of(2026, 12, 15, 14, 0)])
        assertNull(hours[LocalDateTime.of(2026, 12, 15, 22, 0)])
    }

    @Test
    fun totalThatStartsAgainIsNotSummedUp() {
        val s = session()
        s.onReport(steps(24, 9, 3000))
        s.onReport(steps(24, 10, 5000))
        s.onReport(steps(24, 11, 200))
        s.onReport(steps(24, 12, 900))
        val hours = s.hours()
        assertEquals(3000L + 2000L + 200L + 700L, hours.values.sum())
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
    }
}

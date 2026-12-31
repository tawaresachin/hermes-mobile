package com.hermes.mobile.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceTimestampTest {
    @Test
    fun formatsEpochSecondsAsReadableDate() {
        val out = formatDeviceTimestamp(1798743640.78)
        assertTrue(out.matches(Regex("\\d{1,2} [A-Z][a-z]{2} \\d{4}, \\d{2}:\\d{2}")))
    }

    @Test
    fun invalidEpochIsBlank() {
        assertEquals("", formatDeviceTimestamp(0.0))
        assertEquals("", formatDeviceTimestamp(-1.0))
        assertEquals("", formatDeviceTimestamp(Double.NaN))
    }
}

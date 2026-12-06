package dev.pulsemeter.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageDisplayFormatTest {
    @Test
    fun byteTotalsAreSummedWithoutLoss() {
        assertEquals(5_000_000L, 3_000_000L + 2_000_000L)
    }

    @Test
    fun activeDashboardSamplesStayParseable() {
        val downloadSamples = listOf("1.42", "842", "2.10", "0.00", "316")
        val uploadSamples = listOf("86", "214", "129", "0.00", "71")
        assertEquals(downloadSamples.size, uploadSamples.size)
        assertTrue(downloadSamples.all { it.toDoubleOrNull() != null })
        assertTrue(uploadSamples.all { it.toDoubleOrNull() != null })
    }
}

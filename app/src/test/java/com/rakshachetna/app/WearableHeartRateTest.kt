package com.rakshachetna.app

import com.rakshachetna.app.sensors.heartRateBpm
import org.junit.Assert.*
import org.junit.Test

class WearableHeartRateTest {
    @Test fun decodesUnsignedAndLittleEndianMeasurements() {
        assertEquals(180, heartRateBpm(byteArrayOf(0, 180.toByte())))
        assertEquals(300, heartRateBpm(byteArrayOf(1, 44, 1)))
        assertEquals(72, heartRateBpm(byteArrayOf(6, 72)))
    }

    @Test fun ignoresMissingContactAndMalformedMeasurements() {
        assertNull(heartRateBpm(byteArrayOf(4, 72)))
        assertNull(heartRateBpm(byteArrayOf(1, 72)))
        assertNull(heartRateBpm(byteArrayOf(0, 0)))
        assertNull(heartRateBpm(byteArrayOf()))
    }
}

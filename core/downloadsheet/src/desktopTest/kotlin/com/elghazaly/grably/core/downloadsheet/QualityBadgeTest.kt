package com.elghazaly.grably.core.downloadsheet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QualityBadgeTest {
    @Test
    fun badges() {
        assertEquals("HD", qualityBadge(720))
        assertEquals("FHD", qualityBadge(1080))
        assertEquals("2K", qualityBadge(1440))
        assertEquals("4K", qualityBadge(2160))
        assertNull(qualityBadge(480))
        assertNull(qualityBadge(360))
    }
}

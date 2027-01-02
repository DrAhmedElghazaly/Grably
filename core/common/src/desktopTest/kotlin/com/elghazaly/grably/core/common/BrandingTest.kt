package com.elghazaly.grably.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class BrandingTest {
    @Test
    fun fileNamesStayClean() {
        assertEquals("Song(720p)", Branding.fileName("Song(720p)"))
        assertEquals("Song", Branding.fileName("Song - Grably"))
    }
}

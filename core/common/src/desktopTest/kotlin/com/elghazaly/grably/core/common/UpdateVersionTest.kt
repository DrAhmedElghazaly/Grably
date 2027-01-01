package com.elghazaly.grably.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVersionTest {
    @Test fun newerPatchMinorMajor() {
        assertTrue(UpdateVersion.isNewer("v1.3.1", "1.3.0"))
        assertTrue(UpdateVersion.isNewer("1.4.0", "1.3.9"))
        assertTrue(UpdateVersion.isNewer("v2.0.0", "1.9.9"))
        assertFalse(UpdateVersion.isNewer("v1.3.0", "1.3.0"))
        assertFalse(UpdateVersion.isNewer("v1.2.9", "1.3.0"))
    }

    @Test fun prereleaseOrdering() {
        assertTrue(UpdateVersion.isNewer("v1.4.0-beta", "1.3.0"))
        assertTrue(UpdateVersion.isNewer("v1.4.0", "1.4.0-beta"))
        assertFalse(UpdateVersion.isNewer("v1.4.0-beta", "1.4.0"))
        assertTrue(UpdateVersion.isNewer("v1.4.0-beta.2", "1.4.0-beta.1"))
        assertTrue(UpdateVersion.isNewer("v1.4.0-beta.10", "1.4.0-beta.2"))
    }

    @Test fun garbageTagsNeverUpdate() {
        assertFalse(UpdateVersion.isNewer(null, "1.3.0"))
        assertFalse(UpdateVersion.isNewer("", "1.3.0"))
        assertFalse(UpdateVersion.isNewer("latest", "1.3.0"))
        assertFalse(UpdateVersion.isNewer("v1.x.0", "1.3.0"))
    }

    @Test fun displayStripsV() {
        assertEquals("1.4.0-beta", UpdateVersion.display("v1.4.0-beta"))
        assertEquals("1.4.0", UpdateVersion.display("1.4.0"))
    }
}

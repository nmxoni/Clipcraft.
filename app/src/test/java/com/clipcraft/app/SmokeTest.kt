package com.clipcraft.app

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun appNameIsClipCraft() {
        assertEquals("ClipCraft", AppInfo.NAME)
    }
}

package com.mudlej.mjgallery.preferences

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WhatsNewTest {
    @Test
    fun `a fresh install marks the release seen without showing it`() {
        assertEquals(WhatsNewStep.MARK_SEEN, whatsNewStep(null, "1.2.0") { false })
    }

    @Test
    fun `an update from a version that stored nothing shows it`() {
        assertEquals(WhatsNewStep.SHOW, whatsNewStep(null, "1.2.0") { true })
    }

    @Test
    fun `the release already shown is not shown again and the install is not checked`() {
        assertEquals(WhatsNewStep.NONE, whatsNewStep("1.2.0", "1.2.0") { error("install checked") })
    }

    @Test
    fun `a newer release shows it whatever the install`() {
        assertEquals(WhatsNewStep.SHOW, whatsNewStep("1.2.0", "1.3.0") { false })
        assertEquals(WhatsNewStep.SHOW, whatsNewStep("1.2.0", "1.10.0") { false })
        assertEquals(WhatsNewStep.SHOW, whatsNewStep("1.2", "1.2.1") { false })
        assertEquals(WhatsNewStep.SHOW, whatsNewStep("1.9.9", "2.0.0") { false })
    }

    @Test
    fun `an older release after a downgrade is not shown`() {
        assertEquals(WhatsNewStep.NONE, whatsNewStep("1.3.0", "1.2.0") { true })
        assertEquals(WhatsNewStep.NONE, whatsNewStep("1.2.0", "1.2") { true })
    }

    @Test
    fun `an install counts as an update only when it was replaced after the first install`() {
        assertFalse(installedAsUpdate(firstInstallTime = 1_000, lastUpdateTime = 1_000))
        assertTrue(installedAsUpdate(firstInstallTime = 1_000, lastUpdateTime = 5_000))
    }
}

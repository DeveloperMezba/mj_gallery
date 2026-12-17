package com.mudlej.mjgallery.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mudlej.mjgallery.design.MjGalleryTheme
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WhatsNewAfterUpdateTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun anOlderShownReleaseOpensWhatsNewOnceAndRecordsTheCurrentRelease() {
        val recorded = CopyOnWriteArrayList<String>()
        compose.setContent { MjGalleryTheme { WhatsNewAfterUpdate("1.1.0", "1.2.0") { recorded += it } } }

        compose.waitUntil(timeoutMillis = 5_000) { recorded.isNotEmpty() }
        compose.onNodeWithTag("whats-new").assertIsDisplayed()
        assertEquals(listOf(WHATS_NEW_RELEASE), recorded.toList())

        Espresso.pressBack()
        compose.onNodeWithTag("whats-new").assertDoesNotExist()
        assertEquals(listOf(WHATS_NEW_RELEASE), recorded.toList())
    }

    @Test
    fun theCurrentShownReleaseOpensNothing() {
        val recorded = CopyOnWriteArrayList<String>()
        compose.setContent { MjGalleryTheme { WhatsNewAfterUpdate(WHATS_NEW_RELEASE, "1.2.0") { recorded += it } } }

        Thread.sleep(SETTLE_MILLIS)
        compose.waitForIdle()
        compose.onNodeWithTag("whats-new").assertDoesNotExist()
        assertEquals(emptyList<String>(), recorded.toList())
    }

    private companion object {
        const val SETTLE_MILLIS = 1_000L
    }
}

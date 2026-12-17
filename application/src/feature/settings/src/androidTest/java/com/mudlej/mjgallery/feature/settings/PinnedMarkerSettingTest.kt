package com.mudlej.mjgallery.feature.settings

import android.content.Context
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mudlej.mjgallery.design.MjGalleryTheme
import com.mudlej.mjgallery.domain.navigation.SettingTarget
import com.mudlej.mjgallery.domain.navigation.SettingsPage
import com.mudlej.mjgallery.preferences.AppChoice
import com.mudlej.mjgallery.preferences.AppLocale
import com.mudlej.mjgallery.preferences.AppPalette
import com.mudlej.mjgallery.preferences.AppTheme
import com.mudlej.mjgallery.preferences.PinnedMarker
import com.mudlej.mjgallery.preferences.TimelineGridColumnChoice
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PinnedMarkerSettingTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theStyleDialogShowsBothStylesAndAppliesThePickedOneInEnglishAndArabic() {
        var language by mutableStateOf("en")
        var marker by mutableStateOf(PinnedMarker.PIN)
        val picked = CopyOnWriteArrayList<Pair<AppChoice, Enum<*>>>()
        compose.setContent {
            val context = localizedContext(language)
            CompositionLocalProvider(
                LocalContext provides context,
                LocalConfiguration provides context.resources.configuration,
                LocalLayoutDirection provides if (language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                MjGalleryTheme {
                    SettingsPageScreen(
                        state = SettingsPageState(
                            page = SettingsPage.BROWSING,
                            target = SettingTarget.PINNED_MARKER,
                            locale = AppLocale.SYSTEM,
                            theme = AppTheme.SYSTEM,
                            palette = AppPalette.DYNAMIC,
                            compactTimelineGridColumns = TimelineGridColumnChoice.AUTOMATIC,
                            expandedTimelineGridColumns = TimelineGridColumnChoice.AUTOMATIC,
                        ).copy(choices = mapOf(AppChoice.PINNED_MARKER to marker)),
                        callbacks = SettingsPageCallbacks(
                            onBack = {},
                            onSelectLocale = {},
                            onSelectTheme = {},
                            onSelectPalette = {},
                            onSelectChoice = { choice, value ->
                                picked += choice to value
                                marker = value as PinnedMarker
                            },
                        ),
                    )
                }
            }
        }
        for ((languageTag, choice) in listOf("en" to PinnedMarker.GLOW, "ar" to PinnedMarker.PIN)) {
            compose.runOnIdle { language = languageTag }
            val context = localizedContext(languageTag)
            val row = hasText(context.getString(R.string.settings_pinned_marker))
                .and(hasText(context.getString(choiceLabel(marker))))
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(row)
            compose.onNode(row).performClick()
            compose.onNodeWithTag("pinned-marker-${marker.name}").assertIsDisplayed().assertIsSelected()
            compose.onNodeWithTag("pinned-marker-${choice.name}").assertIsDisplayed().assertIsNotSelected()
            val label = hasText(context.getString(choiceLabel(choice)))
                .or(hasText(compose.activity.getString(choiceLabel(choice))))
            compose.onNode(hasTestTag("pinned-marker-${choice.name}").and(label)).performClick()
            compose.onNodeWithTag("pinned-marker-${choice.name}").assertDoesNotExist()
            compose.onNode(hasText(context.getString(choiceLabel(choice)))).assertIsDisplayed()
        }
        assertEquals(
            listOf(AppChoice.PINNED_MARKER to PinnedMarker.GLOW, AppChoice.PINNED_MARKER to PinnedMarker.PIN),
            picked.toList(),
        )
    }

    private fun localizedContext(languageTag: String): Context {
        val configuration = Configuration(compose.activity.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(languageTag))
        }
        return compose.activity.createConfigurationContext(configuration)
    }
}

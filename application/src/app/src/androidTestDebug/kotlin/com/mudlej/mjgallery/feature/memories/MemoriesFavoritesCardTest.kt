package com.mudlej.mjgallery.feature.memories

import android.content.res.Configuration
import android.icu.text.NumberFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mudlej.mjgallery.design.MjGalleryTheme
import com.mudlej.mjgallery.design.MjLayoutBounds
import com.mudlej.mjgallery.design.MjRootLayoutRegion
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.memories.MemoryCohort
import com.mudlej.mjgallery.domain.memories.MemoryMilestone
import com.mudlej.mjgallery.domain.memories.MemoryMilestoneUnit
import com.mudlej.mjgallery.library.MemoryCard
import com.mudlej.mjgallery.media.PreviewRenderer
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoriesFavoritesCardTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    @Test
    fun theCardLeadsTheGridAcrossBothColumnsAndOpensOrPlays() {
        compose.setContent {
            Localized("en-US", LayoutDirection.Ltr) {
                Screen(MemoriesScreenState.Ready(DAY, CARDS), FAVORITES, Modifier.phone())
            }
        }

        val card = compose.onNodeWithContentDescription("Favorites, 12 items").assertIsDisplayed()
        val bounds = card.getUnclippedBoundsInRoot()
        val memory = compose.onNodeWithContentDescription("3 months ago", substring = true).getUnclippedBoundsInRoot()
        assertEquals(328f, bounds.width.value, 1f)
        assertTrue(bounds.bottom <= memory.top)
        assertTrue(bounds.height < memory.height)
        val play = compose.onNodeWithContentDescription("Play favorites").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        val playBounds = play.getUnclippedBoundsInRoot()
        assertTrue(bounds.right - playBounds.right < playBounds.left - bounds.left)

        card.performClick()
        play.performClick()
        compose.runOnIdle { assertEquals(listOf("open", "play"), calls) }
    }

    @Test
    fun anEmptyMemoriesPageShowsTheCardAboveItsMessageAndAction() {
        var favorites by mutableStateOf<MemoryFavorites?>(null)
        compose.setContent {
            Localized("en-US", LayoutDirection.Ltr) { Screen(MemoriesScreenState.Empty, favorites, Modifier.phone()) }
        }
        compose.onNodeWithText("No milestones today").assertIsDisplayed()
        compose.onNodeWithContentDescription("Favorites, 12 items").assertDoesNotExist()

        favorites = FAVORITES
        val card = compose.onNodeWithContentDescription("Favorites, 12 items").assertIsDisplayed().getUnclippedBoundsInRoot()
        val message = compose.onNodeWithText("No milestones today").assertIsDisplayed().getUnclippedBoundsInRoot()
        compose.onNodeWithText("Choose albums").assertIsDisplayed()
        assertTrue(card.bottom <= message.top)
        compose.onNodeWithContentDescription("Play favorites").performClick()
        compose.runOnIdle { assertEquals(listOf("play"), calls) }
    }

    @Test
    fun cardsThatArriveFirstStillShowTheCardAtTheTop() {
        var favorites by mutableStateOf<MemoryFavorites?>(null)
        compose.setContent {
            Localized("en-US", LayoutDirection.Ltr) { Screen(MemoriesScreenState.Ready(DAY, CARDS), favorites, Modifier.phone()) }
        }
        compose.onNodeWithContentDescription("3 months ago", substring = true).assertIsDisplayed()
        favorites = FAVORITES
        compose.onNodeWithContentDescription("Favorites, 12 items").assertIsDisplayed()
        favorites = null
        compose.onNodeWithContentDescription("Favorites, 12 items").assertDoesNotExist()
        compose.onNodeWithContentDescription("3 months ago", substring = true).assertIsDisplayed()
    }

    @Test
    fun arabicMirrorsTheCardAndUsesArabicPlurals() {
        val numbers = NumberFormat.getIntegerInstance(Locale.forLanguageTag("ar"))
        compose.setContent {
            Localized("ar", LayoutDirection.Rtl) { Screen(MemoriesScreenState.Ready(DAY, CARDS), FAVORITES, Modifier.phone()) }
        }
        val card = compose.onNodeWithContentDescription("المفضلة، ${numbers.format(12)} عنصرًا").assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val play = compose.onNodeWithContentDescription("تشغيل المفضلة").getUnclippedBoundsInRoot()
        assertTrue(play.left - card.left < card.right - play.right)
    }

    @Test
    fun aSecondRegionNeverRepeatsTheCard() {
        compose.setContent {
            Localized("en-US", LayoutDirection.Ltr) {
                Screen(
                    MemoriesScreenState.Ready(DAY, CARDS),
                    FAVORITES,
                    Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(700.dp, 800.dp),
                    listOf(
                        MjRootLayoutRegion(MjLayoutBounds(0f, 0f, 340f, 800f), 152f),
                        MjRootLayoutRegion(MjLayoutBounds(360f, 0f, 700f, 800f), 0f),
                    ),
                )
            }
        }
        compose.onAllNodes(hasTestTag(MEMORIES_FAVORITES_TEST_TAG)).assertCountEquals(1)
        assertTrue(compose.onNodeWithTag(MEMORIES_FAVORITES_TEST_TAG).getUnclippedBoundsInRoot().right <= 340.dp)
    }

    private fun Modifier.phone() = wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(360.dp, 800.dp)

    @Composable
    private fun Screen(
        state: MemoriesScreenState,
        favorites: MemoryFavorites?,
        modifier: Modifier = Modifier,
        layoutRegions: List<MjRootLayoutRegion> = emptyList(),
    ) {
        MjGalleryTheme {
            MemoriesScreen(
                state = state,
                previewRenderer = PreviewRenderer { _, tileModifier -> Box(tileModifier) },
                onOpenMemory = { _, _ -> calls += "memory" },
                onRequestAccess = {},
                onRetry = {},
                onOpenSettings = {},
                modifier = modifier,
                layoutRegions = layoutRegions,
                favorites = favorites,
                onOpenFavorites = { calls += "open" },
                onPlayFavorites = { calls += "play" },
            )
        }
    }

    @Composable
    private fun Localized(languageTag: String, direction: LayoutDirection, content: @Composable () -> Unit) {
        val configuration = Configuration(LocalConfiguration.current).apply { setLocale(Locale.forLanguageTag(languageTag)) }
        val context = LocalContext.current.createConfigurationContext(configuration)
        CompositionLocalProvider(
            LocalContext provides context,
            LocalConfiguration provides configuration,
            LocalLayoutDirection provides direction,
            content = content,
        )
    }

    private companion object {
        val ZONE: ZoneId = ZoneId.of("America/Los_Angeles")
        val TODAY: LocalDate = LocalDate.of(2026, 11, 16)
        val DAY = MemoryDay(TODAY, ZONE)
        val CARDS = listOf(
            card(3, TODAY.minusMonths(3)),
            card(6, TODAY.minusMonths(6)),
        )
        val FAVORITES = MemoryFavorites(12, (1L..4L).map(::tile))

        fun card(months: Int, date: LocalDate) = MemoryCard(
            cohort = MemoryCohort(MemoryMilestone(MemoryMilestoneUnit.MONTHS, months), date.toEpochDay(), ZONE.id),
            count = 2,
            cover = tile(months * 100L),
            start = tile(months * 100L),
            seen = false,
            resume = null,
        )

        fun tile(id: Long) = MediaTile(
            requireNotNull(MediaKey.create("external_primary", MediaKind.IMAGE, id).getOrNull()),
            "$id.jpg", "image/jpeg", 4000, 3000, 0, 0, 0, 1, 1,
        )
    }
}

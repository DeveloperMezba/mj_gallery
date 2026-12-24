package com.mudlej.mjgallery.feature.browse

import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.paging.PagingData
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.TimelinePosition
import com.mudlej.mjgallery.library.Favorites
import com.mudlej.mjgallery.library.MutationFailure
import com.mudlej.mjgallery.library.TimelineReaderFailure
import com.mudlej.mjgallery.library.ViewerWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaFavoriteFeedbackTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aConsentThatCannotBeSentReportsTheFailure() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cancelled = PendingIntent.getActivity(context, 17, Intent(Intent.ACTION_VIEW).setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE).also { it.cancel() }.intentSender
        val favorites = CancelledConsentFavorites(cancelled)
        val model = MediaFavoriteViewModel(favorites) { false }
        val snackbar = SnackbarHostState()
        val failed = context.getString(R.string.browse_favorites_failed)
        compose.setContent { MediaFavoriteFeedback(model, snackbar) }

        compose.runOnIdle { model.set(listOf(requireNotNull(MediaKey.create("external_primary", MediaKind.IMAGE, 9).getOrNull())), true) }

        compose.waitUntil(5_000) { snackbar.currentSnackbarData?.visuals?.message == failed }
        compose.runOnIdle {
            assertTrue(favorites.applied.isEmpty())
            assertTrue(model.consent.value == null)
        }
    }

    private class CancelledConsentFavorites(private val sender: IntentSender) : Favorites {
        val applied = mutableListOf<Collection<MediaKey>>()

        override fun observeCount(): Flow<Int> = emptyFlow()
        override fun observeNewest(limit: Int): Flow<List<MediaTile>> = emptyFlow()
        override fun observeFavorite(key: MediaKey): Flow<Boolean> = emptyFlow()
        override suspend fun favoritesAmong(keys: Collection<MediaKey>): Set<MediaKey> = emptySet()
        override fun observeChanges(): Flow<Unit> = emptyFlow()
        override fun paging(anchor: TimelinePosition?): Flow<PagingData<MediaTile>> = emptyFlow()
        override suspend fun window(anchor: TimelinePosition): Either<TimelineReaderFailure, ViewerWindow> =
            TimelineReaderFailure.NOT_READY.left()
        override suspend fun exact(key: MediaKey): Either<TimelineReaderFailure, MediaTile?> = TimelineReaderFailure.NOT_READY.left()
        override suspend fun request(keys: Collection<MediaKey>, favorite: Boolean): Either<MutationFailure, IntentSender?> =
            sender.right()
        override suspend fun applied(keys: Collection<MediaKey>, favorite: Boolean) { applied += keys }
    }
}

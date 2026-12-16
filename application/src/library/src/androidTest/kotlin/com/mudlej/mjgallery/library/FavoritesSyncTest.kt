package com.mudlej.mjgallery.library

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mudlej.mjgallery.domain.media.MediaKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FavoritesSyncTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var fixture: LibraryCoordinatorFixture
    private val dao get() = fixture.database.libraryDao()
    private val store get() = fixture.mediaStore
    private val coordinator get() = fixture.coordinator
    private val db get() = fixture.database.openHelper.writableDatabase

    @Before fun setUp() {
        context.deleteDatabase(DATABASE_NAME)
        fixture = LibraryCoordinatorFixture(DATABASE_NAME)
    }

    @After fun tearDown() {
        fixture.close()
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test fun aFullScanReadsTheFavoriteFlag() = runTest {
        store.rows = listOf(photo(1), photo(2).copy(isFavorite = true), video(3).copy(isFavorite = true))
        coordinator.refreshForTest()
        assertEquals(setOf(2L, 3L), favorites())
        assertEquals(listOf(false, false), dao.checkpoints(epoch()).map { it.favoritesPending })
        assertTrue(store.favoriteCalls.isEmpty())
    }

    @Test fun aFavoriteToggledByAnotherAppRewritesOnlyThatRowOnTheNextDelta() = runTest {
        store.rows = listOf(photo(1), photo(2), photo(3).copy(isFavorite = true))
        coordinator.refreshForTest()
        val before = coordinator.state.value as LibraryState.Ready
        countMediaWrites()
        store.rows = listOf(photo(1), photo(2).copy(isFavorite = true, generationModified = 2), photo(3).copy(isFavorite = true))
        store.fence = store.fence.withFence("external_primary", "v1", 2)

        coordinator.refreshForTest(RefreshTrigger.RESUME)

        assertEquals(setOf(2L, 3L), favorites())
        assertEquals(listOf("UPDATE"), writes())
        assertEquals(2L, dao.checkpoint("external_primary")?.durableGeneration)
        assertEquals(before.itemCount, (coordinator.state.value as LibraryState.Ready).itemCount)

        store.rows = listOf(photo(1), photo(2).copy(isFavorite = true, generationModified = 2), photo(3).copy(generationModified = 3))
        store.fence = store.fence.withFence("external_primary", "v1", 3)
        coordinator.refreshForTest(RefreshTrigger.RESUME)
        assertEquals(setOf(2L), favorites())
        assertEquals(listOf("UPDATE", "UPDATE"), writes())

        coordinator.refreshForTest(RefreshTrigger.RESUME)
        assertEquals(listOf("UPDATE", "UPDATE"), writes())
    }

    @Test fun anExactChangeCarriesTheFavoriteFlag() = runTest {
        store.rows = listOf(photo(1), photo(2))
        coordinator.start(this)
        coordinator.state.first { it is LibraryState.Ready && it.itemCount == 2 }
        store.rows = listOf(photo(1), photo(2).copy(isFavorite = true, generationModified = 2))
        store.fence = store.fence.withFence("external_primary", "v1", 2)
        fixture.invalidations.emit(LibraryInvalidation.Exact(key("external_primary", MediaKind.IMAGE, 2)))
        awaitCondition { favorites() == setOf(2L) }
    }

    @Test fun anUpgradedLibraryBackfillsFavoritesOncePerVolumeWithoutRewritingOtherRows() = runTest {
        val primary = (1L..20L).map { photo(it).copy(isFavorite = it % 4 == 0L) } + video(21).copy(isFavorite = true)
        val card = listOf(photo(30, "card").copy(isFavorite = true), photo(31, "card"))
        store.rows = primary + card
        coordinator.refreshForTest()
        forgetFavorites()
        countMediaWrites()

        coordinator.refreshForTest(RefreshTrigger.RESUME)

        assertEquals(setOf(4L, 8L, 12L, 16L, 20L, 21L, 30L), favorites())
        assertEquals(List(7) { "UPDATE" }, writes())
        assertEquals(listOf("card", "external_primary"), store.favoriteCalls.sorted())
        assertEquals(listOf(false, false), dao.checkpoints(epoch()).map { it.favoritesPending })
        assertEquals(1, store.snapshotCalls)

        coordinator.refreshForTest(RefreshTrigger.RESUME)
        assertEquals(2, store.favoriteCalls.size)
        assertEquals(7, writes().size)
    }

    @Test fun theBackfillLeavesRowsANewerSyncAlreadyWrote() = runTest {
        store.rows = listOf(photo(1).copy(isFavorite = true), photo(2).copy(isFavorite = true))
        coordinator.refreshForTest()
        forgetFavorites()
        db.execSQL("UPDATE media_item SET generationModified = 9 WHERE mediaStoreId = 2")
        coordinator.refreshForTest(RefreshTrigger.RESUME)
        assertEquals(setOf(1L), favorites())
        assertFalse(dao.checkpoint("external_primary")!!.favoritesPending)
    }

    @Test fun aFailedFavoriteQueryKeepsTheVolumePendingAndStillSyncs() = runTest {
        store.rows = listOf(photo(1).copy(isFavorite = true), photo(2))
        coordinator.refreshForTest()
        forgetFavorites()
        store.favoriteFailure = MediaStoreFailure.QueryUnavailable("external_primary", MediaKind.IMAGE)
        store.rows = listOf(photo(1).copy(isFavorite = true), photo(2), photo(3).copy(generationModified = 2))
        store.fence = store.fence.withFence("external_primary", "v1", 2)

        coordinator.refreshForTest(RefreshTrigger.RESUME)

        assertEquals(3, dao.timelineCount())
        assertEquals(emptySet<Long>(), favorites())
        assertTrue(dao.checkpoint("external_primary")!!.favoritesPending)
        assertFalse((coordinator.state.value as LibraryState.Ready).refreshFailed)
        store.favoriteFailure = null
        coordinator.refreshForTest(RefreshTrigger.RESUME)
        assertEquals(setOf(1L), favorites())
        assertFalse(dao.checkpoint("external_primary")!!.favoritesPending)
    }

    @Test fun anOptimisticFavoriteAgreesWithTheNextSync() = runTest {
        store.rows = listOf(photo(1), photo(2))
        coordinator.refreshForTest()
        val favorites = RoomFavorites(fixture.database, context)
        favorites.applied(listOf(key("external_primary", MediaKind.IMAGE, 1)), true)
        assertEquals(setOf(1L), favorites())
        countMediaWrites()
        store.rows = listOf(photo(1).copy(isFavorite = true, generationModified = 2), photo(2))
        store.fence = store.fence.withFence("external_primary", "v1", 2)
        coordinator.refreshForTest(RefreshTrigger.RESUME)
        assertEquals(setOf(1L), favorites())
        assertEquals(listOf("UPDATE"), writes())
    }

    private fun forgetFavorites() {
        db.execSQL("UPDATE media_item SET isFavorite = 0")
        db.execSQL("UPDATE volume_checkpoint SET favoritesPending = 1")
    }

    private fun photo(id: Long, volume: String = "external_primary") = row(volume, MediaKind.IMAGE, id).copy(relativePath = "DCIM/Camera/")
    private fun video(id: Long) = row("external_primary", MediaKind.VIDEO, id).copy(relativePath = "DCIM/Camera/")

    private suspend fun epoch() = dao.accessState()!!.accessEpoch

    private fun favorites(): Set<Long> = db.query("SELECT mediaStoreId FROM media_item WHERE isFavorite = 1").use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getLong(0)) }
    }

    private fun countMediaWrites() {
        db.execSQL("CREATE TABLE media_writes (operation TEXT NOT NULL)")
        for (operation in listOf("INSERT", "UPDATE", "DELETE")) {
            db.execSQL("CREATE TRIGGER count_media_$operation AFTER $operation ON media_item " +
                "BEGIN INSERT INTO media_writes VALUES ('$operation'); END")
        }
    }

    private fun writes(): List<String> = db.query("SELECT operation FROM media_writes ORDER BY rowid").use { cursor ->
        buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }

    private companion object {
        const val DATABASE_NAME = "library-favorites-sync-test.db"
    }
}

package com.mudlej.mjgallery.library

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import arrow.core.Either
import com.mudlej.mjgallery.domain.media.MediaKind
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FavoritesDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val resolver get() = context.contentResolver
    private val token = UUID.randomUUID().toString()
    private lateinit var fixture: LibraryCoordinatorFixture
    private lateinit var uri: Uri

    @Before fun setup() {
        fixture = LibraryCoordinatorFixture()
        fixture.volumes.names = setOf(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        uri = checkNotNull(resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "favorite-$token.png")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/mj-favorite-test-$token/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }))
        writePng(8)
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    }

    private fun writePng(edge: Int) = resolver.openOutputStream(uri, "wt")!!.use { output ->
        val bitmap = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)
        try { bitmap.compress(Bitmap.CompressFormat.PNG, 100, output) } finally { bitmap.recycle() }
    }

    private fun storeSize(): Long = resolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)!!
        .use { assertTrue(it.moveToFirst()); it.getLong(0) }

    private fun generations(): Pair<Long, Long> = fixture.database.openHelper.writableDatabase.query(
        "SELECT generationModified, IFNULL(contentGeneration, generationModified) FROM media_item WHERE mediaStoreId = ?",
        arrayOf<Any>(ContentUris.parseId(uri))).use { assertTrue(it.moveToFirst()); it.getLong(0) to it.getLong(1) }

    @After fun close() {
        try { resolver.delete(uri, null, null) } finally { fixture.close() }
    }

    @Test fun theProviderFlagReachesTheProjectionThroughScansDeltasAndTheBackfill() = runBlocking {
        setFavorite(true)
        refresh()
        assertTrue(projected())

        setFavorite(false)
        refresh()
        assertFalse(projected())

        setFavorite(true)
        refresh()
        assertTrue(projected())

        val db = fixture.database.openHelper.writableDatabase
        db.execSQL("UPDATE media_item SET isFavorite = 0")
        db.execSQL("UPDATE volume_checkpoint SET favoritesPending = 1")
        refresh()
        assertTrue(projected())
        assertFalse(fixture.database.libraryDao().checkpoint(MediaStore.VOLUME_EXTERNAL_PRIMARY)!!.favoritesPending)
    }

    @Test fun aFavoriteKeepsTheContentIdentityUntilTheFileChanges() = runBlocking {
        refresh()
        val original = generations()
        assertEquals(original.first, original.second)

        setFavorite(true)
        refresh()
        val favored = generations()
        assertTrue(favored.first > original.first)
        assertEquals(original.first, favored.second)
        val tile = RoomFavorites(fixture.database, context).exact(key()).getOrNull()!!
        assertEquals(original.first, tile.generationModified)
        assertEquals(favored.first, tile.storeGeneration)

        setFavorite(false)
        refresh()
        assertFalse(projected())
        assertEquals(original.first, generations().second)

        val size = storeSize()
        writePng(16)
        val deadline = System.currentTimeMillis() + 10_000
        while (storeSize() == size && System.currentTimeMillis() < deadline) Thread.sleep(50)
        refresh()
        val rewritten = generations()
        assertTrue(rewritten.first > favored.first)
        assertEquals(rewritten.first, rewritten.second)
    }

    @Test fun anAppliedFavoriteTakesTheProviderGenerationSoTheNextSyncRewritesNothing() = runBlocking {
        refresh()
        val original = generations()
        setFavorite(true)
        RoomFavorites(fixture.database, context).applied(listOf(key()), true)
        val applied = generations()
        assertTrue(projected())
        assertTrue(applied.first > original.first)
        assertEquals(original.first, applied.second)
        val db = fixture.database.openHelper.writableDatabase
        db.execSQL("CREATE TABLE media_writes (operation TEXT NOT NULL)")
        db.execSQL("CREATE TRIGGER count_media_update AFTER UPDATE ON media_item BEGIN INSERT INTO media_writes VALUES ('UPDATE'); END")
        refresh()
        assertEquals(applied, generations())
        assertEquals(0L, db.query("SELECT COUNT(*) FROM media_writes").use { it.moveToFirst(); it.getLong(0) })
    }

    @Test fun aRequestBuildsAnIntentForTheProvider() = runBlocking {
        val favorites = RoomFavorites(fixture.database, context)
        assertTrue(favorites.request(listOf(key()), true) is Either.Right)
        assertTrue(favorites.request(listOf(key()), false) is Either.Right)
    }

    private suspend fun refresh() {
        val media = AndroidMediaStoreGateway(context, Dispatchers.IO, fixture.database.captureDateDao())
        LibraryCoordinator(fixture.permission, fixture.volumes, media, FakeInvalidations(), fixture.database.libraryDao(),
            fixture.gates).refreshForTest(RefreshTrigger.RESUME)
    }

    private fun setFavorite(favorite: Boolean) = assertEquals(1, resolver.update(uri,
        ContentValues().apply { put(MediaStore.MediaColumns.IS_FAVORITE, if (favorite) 1 else 0) }, null, null))

    private fun key() = key(MediaStore.VOLUME_EXTERNAL_PRIMARY, MediaKind.IMAGE, ContentUris.parseId(uri))

    private suspend fun projected(): Boolean =
        fixture.database.favoritesDao().favorite(MediaStore.VOLUME_EXTERNAL_PRIMARY, MediaKind.IMAGE, ContentUris.parseId(uri)) == true
}

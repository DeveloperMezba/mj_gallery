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
        resolver.openOutputStream(uri)!!.use { output ->
            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            try { bitmap.compress(Bitmap.CompressFormat.PNG, 100, output) } finally { bitmap.recycle() }
        }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    }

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

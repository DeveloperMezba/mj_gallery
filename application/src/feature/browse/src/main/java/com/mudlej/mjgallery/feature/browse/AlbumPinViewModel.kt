package com.mudlej.mjgallery.feature.browse

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.library.Pins
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@HiltViewModel
internal class AlbumPinViewModel @Inject constructor(private val pins: Pins) : ViewModel() {
    private val writes = PinWrites(viewModelScope)
    val writeFailed: Flow<Unit> = writes.failed

    fun pinned(album: AlbumId): Flow<Boolean?> = pins.albumPinChanges().map {
        try { pins.albumPinned(album) } catch (_: SQLiteException) { null }
    }

    fun setPinned(album: AlbumId, pinned: Boolean) = writes.launch { if (pinned) pins.pinAlbum(album) else pins.unpinAlbum(album) }
}

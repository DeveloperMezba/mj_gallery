package com.mudlej.mjgallery.integration

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.TimelinePosition
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@HiltViewModel
internal class AlbumFocusViewModel @Inject constructor(
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val mutableOpening = MutableStateFlow(saved.get<ArrayList<String>>(KEY)?.let(::decodeAlbumOpen)?.album)
    val opening: StateFlow<AlbumId?> = mutableOpening.asStateFlow()

    fun request(album: AlbumId, position: TimelinePosition) {
        saved[KEY] = encodeAlbumOpen(album, position)
        mutableOpening.value = album
    }

    fun opened() { mutableOpening.value = null }

    fun take(album: AlbumId): ArrayList<String>? {
        val fields = saved.get<ArrayList<String>>(KEY)?.takeIf { decodeAlbumOpen(it)?.album == album } ?: return null
        saved.remove<ArrayList<String>>(KEY)
        return fields
    }

    private companion object {
        const val KEY = "album.focus.request"
    }
}

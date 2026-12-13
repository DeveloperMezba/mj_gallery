package com.mudlej.mjgallery.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.library.Pins
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltViewModel
internal class AlbumPinViewModel @Inject constructor(private val pins: Pins) : ViewModel() {
    fun pinned(album: AlbumId): Flow<Boolean> = pins.albumPinChanges().map { pins.albumPinned(album) }

    fun setPinned(album: AlbumId, pinned: Boolean) {
        viewModelScope.launch { if (pinned) pins.pinAlbum(album) else pins.unpinAlbum(album) }
    }
}

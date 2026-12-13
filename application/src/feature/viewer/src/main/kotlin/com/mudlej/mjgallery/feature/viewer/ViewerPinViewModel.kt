package com.mudlej.mjgallery.feature.viewer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.library.Pins
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltViewModel
class ViewerPinViewModel @Inject constructor(private val pins: Pins) : ViewModel() {
    fun pinned(scope: PinScope, key: MediaKey): Flow<Boolean> = pins.mediaPinChanges().map { key in pins.pinnedIn(scope, listOf(key)) }
    fun setPinned(scope: PinScope, key: MediaKey, pinned: Boolean) {
        viewModelScope.launch { if (pinned) pins.pin(scope, listOf(key)) else pins.unpin(scope, listOf(key)) }
    }
}

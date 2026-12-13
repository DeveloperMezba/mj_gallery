package com.mudlej.mjgallery.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.library.Pins
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltViewModel
internal class SelectionPinViewModel @Inject constructor(private val pins: Pins) : ViewModel() {
    fun allPinned(scope: PinScope, keys: Set<MediaKey>): Flow<Boolean> = pins.mediaPinChanges().map {
        try {
            keys.isNotEmpty() && pins.pinnedIn(scope, keys).size == keys.size
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            false
        }
    }

    fun setPinned(scope: PinScope, keys: List<MediaKey>, pinned: Boolean) {
        viewModelScope.launch { if (pinned) pins.pin(scope, keys) else pins.unpin(scope, keys) }
    }
}

internal class SelectionPin(val allPinned: Boolean, val toggle: () -> Unit)

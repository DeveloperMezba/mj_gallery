package com.mudlej.mjgallery.feature.browse

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.library.Pins
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal enum class SelectionPinLookup { Pending, Mixed, AllPinned, Failed }

@HiltViewModel
internal class SelectionPinViewModel @Inject constructor(private val pins: Pins) : ViewModel() {
    fun lookup(scope: PinScope, keys: Set<MediaKey>): Flow<SelectionPinLookup> = flow {
        emit(SelectionPinLookup.Pending)
        pins.mediaPinChanges().collect {
            emit(
                try {
                    if (keys.isNotEmpty() && pins.pinnedIn(scope, keys).size == keys.size) SelectionPinLookup.AllPinned
                    else SelectionPinLookup.Mixed
                } catch (failure: SQLiteException) {
                    SelectionPinLookup.Failed
                },
            )
        }
    }

    private val writes = PinWrites(viewModelScope)
    val writeFailed: Flow<Unit> = writes.failed

    fun setPinned(scope: PinScope, keys: List<MediaKey>, pinned: Boolean) = writes.launch {
        if (pinned) pins.pin(scope, keys) else pins.unpin(scope, keys)
    }
}

internal enum class SelectionPinPlace { TIMELINE, ALBUM, FOLDER }

internal class SelectionPin(val lookup: SelectionPinLookup, val place: SelectionPinPlace, val toggle: () -> Unit)

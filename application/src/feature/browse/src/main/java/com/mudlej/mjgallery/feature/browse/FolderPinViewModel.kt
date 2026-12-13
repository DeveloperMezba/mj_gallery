package com.mudlej.mjgallery.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mudlej.mjgallery.domain.media.FolderId
import com.mudlej.mjgallery.library.FolderEntry
import com.mudlej.mjgallery.library.Pins
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltViewModel
internal class FolderPinViewModel @Inject constructor(private val pins: Pins) : ViewModel() {
    fun pinnedFolders(parent: FolderId?): Flow<List<FolderEntry.Directory>> = pins.observePinnedFolders(parent)

    fun shortcuts(): Flow<List<FolderEntry.Directory>> = pins.observeShortcuts()

    fun state(folder: FolderId): Flow<FolderPinState> = pins.folderPinChanges().map {
        FolderPinState(pins.folderPinned(folder), pins.hasShortcut(folder))
    }

    fun setPinned(folder: FolderId, pinned: Boolean) {
        viewModelScope.launch { if (pinned) pins.pinFolder(folder) else pins.unpinFolder(folder) }
    }

    fun setShortcut(folder: FolderId, shortcut: Boolean) {
        viewModelScope.launch { if (shortcut) pins.addShortcut(folder) else pins.removeShortcut(folder) }
    }
}

internal data class FolderPinState(val pinned: Boolean, val shortcut: Boolean)

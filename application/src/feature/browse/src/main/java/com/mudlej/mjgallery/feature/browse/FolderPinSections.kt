package com.mudlej.mjgallery.feature.browse

import android.text.BidiFormatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mudlej.mjgallery.design.MjAnchoredMenu
import com.mudlej.mjgallery.design.MjOverflowItem
import com.mudlej.mjgallery.domain.media.FolderId
import com.mudlej.mjgallery.library.FolderEntry
import java.text.NumberFormat

@Composable
internal fun folderPinMenu(folder: FolderId, pins: FolderPinViewModel): List<MjOverflowItem> {
    val state = remember(folder, pins) { pins.state(folder) }.collectAsState(null).value ?: return emptyList()
    return listOf(
        MjOverflowItem(
            stringResource(if (state.pinned) R.string.browse_unpin_folder else R.string.browse_pin_folder),
            icon = if (state.pinned) Icons.Outlined.PushPin else Icons.Rounded.PushPin,
        ) { pins.setPinned(folder, !state.pinned) },
        MjOverflowItem(
            stringResource(if (state.shortcut) R.string.browse_remove_shortcut else R.string.browse_add_shortcut),
            icon = if (state.shortcut) Icons.Outlined.BookmarkBorder else Icons.Rounded.Bookmark,
        ) { pins.setShortcut(folder, !state.shortcut) },
    )
}

private const val FOLDER_SECTION_LIMIT = 5

@Composable
internal fun ShortcutsSection(
    shortcuts: List<FolderEntry.Directory>,
    preview: TimelinePreview,
    onOpen: (FolderId) -> Unit,
    menu: @Composable (FolderId) -> List<MjOverflowItem>,
) {
    FolderSection(shortcuts, preview, onOpen, menu, stringResource(R.string.browse_shortcuts), shortcut = true)
}

@Composable
internal fun PinnedFoldersSection(
    folders: List<FolderEntry.Directory>,
    preview: TimelinePreview,
    onOpen: (FolderId) -> Unit,
    menu: @Composable (FolderId) -> List<MjOverflowItem>,
    title: String? = null,
) {
    FolderSection(folders, preview, onOpen, menu, title, shortcut = false)
}

@Composable
private fun FolderSection(
    folders: List<FolderEntry.Directory>,
    preview: TimelinePreview,
    onOpen: (FolderId) -> Unit,
    menu: @Composable (FolderId) -> List<MjOverflowItem>,
    title: String?,
    shortcut: Boolean,
) {
    var showAll by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        if (title != null) {
            if (shortcut) PinSectionTitle(title) else PinnedFolderTitle(title)
        }
        val shown = folders.take(FOLDER_SECTION_LIMIT)
        shown.forEachIndexed { index, entry ->
            FolderPinRow(entry, groupPosition(index, shown.size), preview, onOpen, menu, shortcut)
        }
        if (folders.size > FOLDER_SECTION_LIMIT) {
            TextButton(onClick = { showAll = true }, modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.browse_folder_show_all))
            }
        }
        Spacer(Modifier.height(if (shortcut) 12.dp else 8.dp))
    }
    if (showAll && folders.isNotEmpty()) {
        AlertDialog(onDismissRequest = { showAll = false }, title = { if (title != null) Text(title) },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                    itemsIndexed(folders, key = { _, entry -> entry.id.stableKey }) { index, entry ->
                        FolderPinRow(entry, groupPosition(index, folders.size), preview,
                            { showAll = false; onOpen(it) }, menu, shortcut)
                    }
                }
            }, confirmButton = {
                TextButton(onClick = { showAll = false }) { Text(stringResource(R.string.browse_folder_close)) }
            })
    }
}

@Composable
internal fun PinSectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp)
            .semantics { heading() })
}

@Composable
private fun PinnedFolderTitle(title: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = TIMELINE_DAY_HEADER_HEIGHT)
        .padding(horizontal = TIMELINE_DAY_HEADER_INSET + TIMELINE_GRID_HORIZONTAL_PADDING_DP.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = timelineDayHeaderStyle(), modifier = Modifier.semantics { heading() })
        Icon(Icons.Rounded.PushPin, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun FolderPinRow(
    entry: FolderEntry.Directory,
    position: GroupPosition,
    preview: TimelinePreview,
    onOpen: (FolderId) -> Unit,
    menu: @Composable (FolderId) -> List<MjOverflowItem>,
    shortcut: Boolean,
) {
    val locale = LocalConfiguration.current.locales[0]
    val name = BidiFormatter.getInstance(locale).unicodeWrap(entry.id.name)
    val count = pluralStringResource(R.plurals.browse_album_item_count, entry.itemCount,
        NumberFormat.getIntegerInstance(locale).format(entry.itemCount))
    val context = folderContext(entry.id)
    val description = stringResource(R.string.browse_folder_description, name, count, context)
    val haptics = LocalHapticFeedback.current
    val optionsLabel = stringResource(R.string.browse_folder_options)
    var options by remember(entry.id) { mutableStateOf(false) }
    val items = if (options) menu(entry.id) else emptyList()
    MjAnchoredMenu(options && items.isNotEmpty(), { options = false }, items) {
        CollectionRow(name, count, description, entry.cover, preview, onOpen = { onOpen(entry.id) },
            path = context.takeIf { shortcut }, folderBadge = true, position = position, inset = 16.dp,
            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); options = true },
            onLongClickLabel = optionsLabel, marked = !shortcut)
    }
}

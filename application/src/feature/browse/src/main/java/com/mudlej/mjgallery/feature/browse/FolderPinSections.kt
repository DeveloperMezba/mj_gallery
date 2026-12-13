package com.mudlej.mjgallery.feature.browse

import android.text.BidiFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

@Composable
internal fun ShortcutsSection(
    shortcuts: List<FolderEntry.Directory>,
    preview: TimelinePreview,
    onOpen: (FolderId) -> Unit,
    onRemove: (FolderId) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Text(
            text = stringResource(R.string.browse_shortcuts),
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
                .semantics { heading() },
        )
        shortcuts.forEachIndexed { index, entry ->
            ShortcutRow(entry, groupPosition(index, shortcuts.size), preview, onOpen, onRemove)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ShortcutRow(
    entry: FolderEntry.Directory,
    position: GroupPosition,
    preview: TimelinePreview,
    onOpen: (FolderId) -> Unit,
    onRemove: (FolderId) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val name = BidiFormatter.getInstance(locale).unicodeWrap(entry.id.name)
    val count = pluralStringResource(R.plurals.browse_album_item_count, entry.itemCount,
        NumberFormat.getIntegerInstance(locale).format(entry.itemCount))
    val context = folderContext(entry.id)
    val description = stringResource(R.string.browse_folder_description, name, count, context)
    val haptics = LocalHapticFeedback.current
    val optionsLabel = stringResource(R.string.browse_folder_options)
    var options by remember { mutableStateOf(false) }
    val showOptions = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        options = true
    }
    val removeLabel = stringResource(R.string.browse_remove_shortcut)
    MjAnchoredMenu(options, { options = false }, listOf(
        MjOverflowItem(removeLabel) { onRemove(entry.id) },
    )) {
        CollectionRow(name, count, description, entry.cover, preview, onOpen = { onOpen(entry.id) },
            path = context, folderBadge = true, position = position, inset = 8.dp, onLongClick = showOptions,
            onLongClickLabel = optionsLabel)
    }
}

@Composable
internal fun PinnedFoldersSection(
    folders: List<FolderEntry.Directory>,
    preview: TimelinePreview,
    onOpen: (FolderId) -> Unit,
    menu: @Composable (FolderId) -> List<MjOverflowItem>,
    title: String? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) Text(title, style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp)
                .semantics { heading() })
        folders.forEachIndexed { index, entry ->
            PinnedFolderRow(entry, groupPosition(index, folders.size), preview, onOpen, menu)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PinnedFolderRow(
    entry: FolderEntry.Directory,
    position: GroupPosition,
    preview: TimelinePreview,
    onOpen: (FolderId) -> Unit,
    menu: @Composable (FolderId) -> List<MjOverflowItem>,
) {
    val locale = LocalConfiguration.current.locales[0]
    val name = BidiFormatter.getInstance(locale).unicodeWrap(entry.id.name)
    val count = pluralStringResource(R.plurals.browse_album_item_count, entry.itemCount,
        NumberFormat.getIntegerInstance(locale).format(entry.itemCount))
    val description = stringResource(R.string.browse_folder_description, name, count, folderContext(entry.id))
    val haptics = LocalHapticFeedback.current
    val optionsLabel = stringResource(R.string.browse_folder_options)
    var options by remember { mutableStateOf(false) }
    val showOptions = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        options = true
    }
    MjAnchoredMenu(options, { options = false }, if (options) menu(entry.id) else emptyList()) {
        CollectionRow(name, count, description, entry.cover, preview, onOpen = { onOpen(entry.id) },
            folderBadge = true, position = position, inset = 16.dp, onLongClick = showOptions,
            onLongClickLabel = optionsLabel, marked = true)
    }
}

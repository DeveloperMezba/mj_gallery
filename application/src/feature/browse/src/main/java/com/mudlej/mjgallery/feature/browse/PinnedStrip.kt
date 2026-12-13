package com.mudlej.mjgallery.feature.browse

import kotlinx.coroutines.delay
import com.mudlej.mjgallery.domain.media.MediaCollectionMembership
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.domain.media.ViewerReturnRequest
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import android.text.BidiFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaTile

internal val PinnedTileSize = 96.dp

@Composable
internal fun PinnedStrip(
    items: List<MediaTile>,
    preview: TimelinePreview,
    returnedKey: MediaKey?,
    modifier: Modifier = Modifier,
    rowState: LazyListState = rememberLazyListState(),
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .testTag("pinned-strip"),
    ) {
        Text(
            text = stringResource(R.string.browse_pinned),
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
                .semantics { heading() },
        )
        LaunchedEffect(returnedKey) {
            val index = items.indexOfFirst { it.key == returnedKey }
            if (returnedKey != null && index >= 0 && rowState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                rowState.scrollToItem(index)
            }
        }
        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items, key = { "${it.key.volumeName}:${it.key.kind}:${it.key.mediaStoreId}" }, contentType = { "pinned" }) { tile ->
                PinnedTile(tile, preview, tile.key == returnedKey)
            }
        }
    }
}

@Composable
private fun PinnedTile(
    tile: MediaTile,
    preview: TimelinePreview,
    returned: Boolean,
) {
    val shape = RoundedCornerShape(16.dp)
    val description = mediaTypeDescription(tile, BidiFormatter.getInstance().unicodeWrap(tile.displayName))
    val edgePx = with(LocalDensity.current) { PinnedTileSize.roundToPx() }
    Box(
        modifier = Modifier
            .size(PinnedTileSize)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .viewerReturnGlow(returned, MaterialTheme.colorScheme.primary)
            .then(if (preview.ownsSemantics) Modifier else Modifier.semantics { contentDescription = description })
            .testTag("pinned-tile:${tile.key.mediaStoreId}"),
    ) {
        preview(
            tile,
            description,
            stringResource(R.string.browse_timeline_preview_unavailable),
            edgePx,
            Modifier.fillMaxSize(),
        )
        MediaTypeBadge(tile, Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
internal fun pinnedReturnKey(viewerReturn: ViewerReturnRequest?, scope: PinScope?): MediaKey? {
    var key by remember { mutableStateOf<MediaKey?>(null) }
    LaunchedEffect(viewerReturn?.id) {
        val request = viewerReturn ?: return@LaunchedEffect
        val pinned = request.collection.membership as? MediaCollectionMembership.Pinned ?: return@LaunchedEffect
        if (scope == null || pinned.scope != scope) return@LaunchedEffect
        key = request.position.key
        delay(2_200)
        key = null
    }
    return key
}

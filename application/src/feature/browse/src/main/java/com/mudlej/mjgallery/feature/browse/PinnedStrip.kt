package com.mudlej.mjgallery.feature.browse

import android.text.BidiFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mudlej.mjgallery.domain.media.MediaCollectionMembership
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.domain.media.ViewerReturnRequest
import java.text.DateFormat
import java.util.Date
import java.util.TimeZone

internal val LocalPinnedColumns = staticCompositionLocalOf<(Float) -> Int> { { 3 } }
internal const val PINNED_VISIBLE_ROWS = 2
internal fun pinnedVisibleRows(count: Int, columns: Int): Int =
    minOf(PINNED_VISIBLE_ROWS, (count + columns - 1) / columns)

@Composable
internal fun PinnedStrip(
    items: List<MediaTile>,
    preview: TimelinePreview,
    returnedKey: MediaKey?,
    modifier: Modifier = Modifier,
) {
    val columnsFor = LocalPinnedColumns.current
    BoxWithConstraints(modifier.fillMaxWidth().testTag("pinned-strip")) {
        val columns = columnsFor(maxWidth.value).coerceAtLeast(1)
        val gap = TIMELINE_GRID_ITEM_GAP_DP.dp
        val cell = (maxWidth - TIMELINE_GRID_HORIZONTAL_PADDING_DP.dp * 2 - gap * (columns - 1)) / columns
        val gridState = rememberLazyGridState()
        LaunchedEffect(returnedKey, items, columns) {
            val index = items.indexOfFirst { it.key == returnedKey }
            if (index >= 0) gridState.scrollToItem(index)
        }
        Column(Modifier.fillMaxWidth()) {
            PinnedDayHeader()
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.padding(horizontal = TIMELINE_GRID_HORIZONTAL_PADDING_DP.dp)
                    .height(cell * pinnedVisibleRows(items.size, columns) +
                        gap * (pinnedVisibleRows(items.size, columns) - 1).coerceAtLeast(0)),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                itemsIndexed(items, key = { _, tile -> tile.key.toString() }) { index, tile ->
                    PinnedTile(tile, preview, tile.key == returnedKey, cell, index, items.size)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PinnedDayHeader() {
    Row(
        Modifier.fillMaxWidth().heightIn(min = TIMELINE_DAY_HEADER_HEIGHT)
            .padding(horizontal = TIMELINE_DAY_HEADER_INSET + TIMELINE_GRID_HORIZONTAL_PADDING_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.browse_pinned), style = timelineDayHeaderStyle(), modifier = Modifier.semantics { heading() })
        Icon(Icons.Rounded.PushPin, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun PinnedTile(
    tile: MediaTile,
    preview: TimelinePreview,
    returned: Boolean,
    size: Dp,
    index: Int,
    count: Int,
) {
    val name = BidiFormatter.getInstance().unicodeWrap(tile.displayName)
    val media = if (tile.key.kind == MediaKind.IMAGE && tile.mimeType != "image/gif")
        stringResource(R.string.browse_pinned_photo_description, name) else mediaTypeDescription(tile, name)
    val date = remember(tile.timelineInstant) {
        tile.timelineInstant.takeIf { it > 0L }?.let {
            DateFormat.getDateTimeInstance().apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(it))
        }
    }
    val details = if (date == null) media else stringResource(R.string.browse_pinned_item_date, media, date)
    val description = stringResource(R.string.browse_pinned_item_position, details, index + 1, count)
    val returnedDescription = if (returned) stringResource(R.string.browse_returned_item_description, description) else description
    val edgePx = with(LocalDensity.current) { size.roundToPx() }
    Box(
        modifier = Modifier
            .size(size)
            .clip(TimelineTileShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .viewerReturnGlow(returned, MaterialTheme.colorScheme.primary)
            .then(if (preview.ownsSemantics) Modifier else Modifier.semantics { contentDescription = returnedDescription })
            .testTag("pinned-tile:${tile.key.mediaStoreId}"),
    ) {
        preview(
            tile,
            returnedDescription,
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
        animate(0f, 1f, animationSpec = tween(RETURN_SWEEP_MILLIS)) { _, _ -> }
        key = null
    }
    return key
}

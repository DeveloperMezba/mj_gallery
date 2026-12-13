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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.domain.media.ViewerReturnRequest
import kotlinx.coroutines.delay

internal val LocalPinnedColumns = staticCompositionLocalOf<(Float) -> Int> { { 3 } }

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
        Column(Modifier.fillMaxWidth()) {
            PinnedDayHeader()
            Column(
                Modifier.padding(horizontal = TIMELINE_GRID_HORIZONTAL_PADDING_DP.dp),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                items.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEach { tile ->
                            key(tile.key.volumeName, tile.key.kind, tile.key.mediaStoreId) {
                                PinnedTile(tile, preview, tile.key == returnedKey, cell)
                            }
                        }
                    }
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
) {
    val description = mediaTypeDescription(tile, BidiFormatter.getInstance().unicodeWrap(tile.displayName))
    val edgePx = with(LocalDensity.current) { size.roundToPx() }
    Box(
        modifier = Modifier
            .size(size)
            .clip(TimelineTileShape)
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

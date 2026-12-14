package com.mudlej.mjgallery.feature.browse

import android.text.BidiFormatter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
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
import java.text.NumberFormat
import java.util.Date
import java.util.TimeZone

internal val LocalPinnedColumns = staticCompositionLocalOf<(Float) -> Int> { { 3 } }
internal const val PINNED_COLLAPSED_ROWS = 3
internal fun pinnedShownCount(count: Int, columns: Int, expanded: Boolean): Int =
    if (expanded) count else minOf(count, PINNED_COLLAPSED_ROWS * columns)

@Composable
internal fun PinnedStrip(
    items: List<MediaTile>,
    preview: TimelinePreview,
    returnedKey: MediaKey?,
    modifier: Modifier = Modifier,
    expanded: MutableState<Boolean> = rememberSaveable { mutableStateOf(false) },
    returnTarget: PinnedReturnTarget? = null,
) {
    val columnsFor = LocalPinnedColumns.current
    BoxWithConstraints(modifier.fillMaxWidth().testTag("pinned-strip")) {
        val columns = columnsFor(maxWidth.value).coerceAtLeast(1)
        val gap = TIMELINE_GRID_ITEM_GAP_DP.dp
        val cell = (maxWidth - TIMELINE_GRID_HORIZONTAL_PADDING_DP.dp * 2 - gap * (columns - 1)) / columns
        val targetIndex = returnTarget?.let { target -> items.indexOfFirst { it.key == target.key } } ?: -1
        val beyondCollapsed = targetIndex >= pinnedShownCount(items.size, columns, false)
        LaunchedEffect(returnTarget, beyondCollapsed) { if (beyondCollapsed) expanded.value = true }
        val open = expanded.value || beyondCollapsed
        val shown = pinnedShownCount(items.size, columns, open)
        Column(Modifier.fillMaxWidth()) {
            PinnedDayHeader()
            Column(
                Modifier.padding(horizontal = TIMELINE_GRID_HORIZONTAL_PADDING_DP.dp),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                for (row in 0 until (shown + columns - 1) / columns) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (index in row * columns until minOf(shown, (row + 1) * columns)) {
                            val tile = items[index]
                            key(tile.key) {
                                PinnedTile(tile, preview, tile.key == returnedKey, cell, index, items.size,
                                    returnTarget?.takeIf { it.key == tile.key }?.let { target ->
                                        Modifier.onGloballyPositioned { target.tile = it }
                                    } ?: Modifier)
                            }
                        }
                    }
                }
            }
            if (items.size > pinnedShownCount(items.size, columns, false)) {
                TextButton(
                    onClick = { expanded.value = !open },
                    modifier = Modifier.padding(horizontal = TIMELINE_DAY_HEADER_INSET).testTag("pinned-strip-toggle"),
                ) {
                    Text(
                        if (open) stringResource(R.string.browse_pinned_show_less)
                        else pluralStringResource(R.plurals.browse_pinned_show_all, items.size,
                            NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(items.size)),
                    )
                }
            } else Spacer(Modifier.height(8.dp))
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
    modifier: Modifier,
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
        modifier = modifier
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
        try {
            animate(0f, 1f, animationSpec = tween(RETURN_SWEEP_MILLIS)) { _, _ -> }
        } finally {
            key = null
        }
    }
    return key
}

package com.mudlej.mjgallery.feature.memories

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mudlej.mjgallery.design.MjCorners
import com.mudlej.mjgallery.design.MjMediaOverlay
import com.mudlej.mjgallery.design.MjSizes
import com.mudlej.mjgallery.media.PreviewRenderer

const val MEMORIES_FAVORITES_TEST_TAG = "memories-favorites"
const val MEMORIES_PLAY_FAVORITES_TEST_TAG = "memories-play-favorites"

internal const val MEMORY_FAVORITES_HEIGHT_SHARE = 0.6f
private val CardShape = RoundedCornerShape(MjCorners.cover)
private val ScrimColor = Color.Black.copy(alpha = 0.62f)
private val SecondaryText = MjMediaOverlay.content.copy(alpha = 0.85f)
private val CoverGap = 2.dp
private val PlaySize = 56.dp
private const val PRESSED_SCALE = 0.97f

@Composable
internal fun MemoryFavoritesCard(
    favorites: MemoryFavorites,
    height: Dp,
    formats: MemoryFormats,
    renderer: PreviewRenderer,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) PRESSED_SCALE else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "memory-favorites-press",
    )
    val title = stringResource(R.string.memories_favorites)
    val count = pluralStringResource(R.plurals.memories_favorites_count, favorites.count, formats.number(favorites.count))
    val description = stringResource(R.string.memories_favorites_description, title, count)
    val focusRing = if (focused) Modifier.border(MjSizes.focusStroke, MaterialTheme.colorScheme.primary, CardShape) else Modifier
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .graphicsLayer {
                scaleX = press
                scaleY = press
                shape = CardShape
                clip = true
            }
            .then(focusRing)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClickLabel = stringResource(R.string.memories_open_favorites),
                role = Role.Button,
                onClick = onOpen,
            )
            .semantics { contentDescription = description }
            .testTag(MEMORIES_FAVORITES_TEST_TAG),
    ) {
        Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.spacedBy(CoverGap)) {
            if (favorites.covers.isEmpty()) MemoryCover(null, height, renderer, Modifier.weight(1f).fillMaxHeight())
            favorites.covers.forEach { MemoryCover(it, height, renderer, Modifier.weight(1f).fillMaxHeight()) }
        }
        Box(
            Modifier.matchParentSize().drawWithCache {
                val scrim = Brush.verticalGradient(listOf(Color.Transparent, ScrimColor), startY = size.height * 0.35f)
                onDrawBehind { drawRect(scrim) }
            },
        )
        Column(Modifier.fillMaxWidth().heightIn(min = height), verticalArrangement = Arrangement.Bottom) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f).clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MjMediaOverlay.content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = count,
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledIconButton(
                    onClick = onPlay,
                    modifier = Modifier.size(PlaySize).testTag(MEMORIES_PLAY_FAVORITES_TEST_TAG),
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                ) {
                    Icon(Icons.Rounded.PlayArrow, stringResource(R.string.memories_play_favorites), Modifier.size(28.dp))
                }
            }
        }
    }
}

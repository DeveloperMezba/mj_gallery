package com.mudlej.mjgallery.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

data class MjOverflowItem(
    val label: String,
    val enabled: Boolean = true,
    val icon: ImageVector? = null,
    val destructive: Boolean = false,
    val alongside: List<MjOverflowItem> = emptyList(),
    val onClick: () -> Unit,
) {
    constructor(label: String, enabled: Boolean, onClick: () -> Unit) : this(label, enabled, null, false, emptyList(), onClick)
}

@Composable
fun MjOverflowMenu(items: List<MjOverflowItem>, modifier: Modifier = Modifier, inTopAppBar: Boolean = false) {
    if (items.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        val label = stringResource(R.string.design_more_options)
        MjTooltip(label) {
            if (inTopAppBar) FilledTonalIconButton(
                onClick = { expanded = true },
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.padding(horizontal = 2.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) { Icon(Icons.Rounded.MoreVert, label) }
            else IconButton(onClick = { expanded = true }, shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(Icons.Rounded.MoreVert, label)
            }
        }
    }
    if (expanded) MjActionSheet(items) { expanded = false }
}

@Composable
fun MjAnchoredMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    items: List<MjOverflowItem>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier) { content() }
    if (expanded && items.isNotEmpty()) MjActionSheet(items, onDismiss)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MjActionSheet(items: List<MjOverflowItem>, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var dismissed by remember { mutableStateOf(false) }
    MjModalSheet({ if (!dismissed) onDismiss() }, state = state) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fitsHalf = rememberPairFit(maxWidth)
            val fits = { item: MjOverflowItem -> fitsHalf(item.label, item.icon != null) }
            val rows = items.flatMap { item ->
                if (item.alongside.size == 1 && !(fits(item) && fits(item.alongside[0])))
                    listOf(item.copy(alongside = emptyList()), item.alongside[0])
                else listOf(item)
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(MjGroupRowGap),
            ) {
                rows.forEachIndexed { index, item ->
                    val position = mjGroupPosition(index, rows.size)
                    val activate = { chosen: MjOverflowItem ->
                        if (!dismissed) {
                            dismissed = true
                            scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }
                            chosen.onClick()
                        }
                    }
                    val row = listOf(item) + item.alongside
                    if (row.size == 1) SheetAction(item, position.shape(), Modifier.fillMaxWidth(), activate)
                    else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(MjGroupRowGap)) {
                        row.forEachIndexed { at, cell ->
                            val shape = position.cellShape(at, row.size)
                            val cellModifier = Modifier.weight(1f).fillMaxHeight()
                            if (row.size == 2) SheetAction(cell, shape, cellModifier, activate, paired = true) else SheetTile(cell, shape, cellModifier, activate)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetAction(item: MjOverflowItem, shape: Shape, modifier: Modifier, onActivate: (MjOverflowItem) -> Unit, paired: Boolean = false) {
    val tint = if (item.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val alpha = if (item.enabled) 1f else 0.38f
    Row(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(enabled = item.enabled, role = Role.Button) { onActivate(item) }
            .heightIn(min = 56.dp)
            .padding(start = if (paired) PairStart else 20.dp, end = if (paired) PairEnd else 20.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (paired) PairGap else 18.dp),
    ) {
        if (item.icon != null) Icon(item.icon, contentDescription = null, modifier = Modifier.size(24.dp),
            tint = (if (item.destructive) tint else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = alpha))
        Text(item.label, style = MaterialTheme.typography.titleMedium, color = tint.copy(alpha = alpha))
    }
}

@Composable
private fun SheetTile(item: MjOverflowItem, shape: Shape, modifier: Modifier, onActivate: (MjOverflowItem) -> Unit) {
    val alpha = if (item.enabled) 1f else 0.38f
    Column(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(enabled = item.enabled, role = Role.Button) { onActivate(item) }
            .heightIn(min = 76.dp)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        if (item.icon != null) Icon(item.icon, contentDescription = null, modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
        Text(item.label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
    }
}

internal fun MjGroupPosition.cellShape(at: Int, count: Int): Shape {
    val top = if (this == MjGroupPosition.FIRST || this == MjGroupPosition.SINGLE) GroupOuter else GroupInner
    val bottom = if (this == MjGroupPosition.LAST || this == MjGroupPosition.SINGLE) GroupOuter else GroupInner
    val start = at == 0
    val end = at == count - 1
    return RoundedCornerShape(topStart = if (start) top else GroupInner, topEnd = if (end) top else GroupInner,
        bottomEnd = if (end) bottom else GroupInner, bottomStart = if (start) bottom else GroupInner)
}

internal val PairStart = 16.dp
internal val PairEnd = 4.dp
internal val PairGap = 10.dp

@Composable
internal fun rememberPairFit(maxWidth: Dp): (String, Boolean) -> Boolean {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.titleMedium
    val density = LocalDensity.current
    val half = with(density) {
        (maxWidth.roundToPx() - 2 * 16.dp.roundToPx() - MjGroupRowGap.roundToPx()) / 2 - PairStart.roundToPx() - PairEnd.roundToPx()
    }
    val iconRoom = with(density) { 24.dp.roundToPx() + PairGap.roundToPx() }
    return { label, icon ->
        measurer.measure(label, style, softWrap = false).size.width <= half - if (icon) iconRoom else 0
    }
}

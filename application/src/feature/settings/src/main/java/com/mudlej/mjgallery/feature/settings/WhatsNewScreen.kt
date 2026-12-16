package com.mudlej.mjgallery.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SwipeDown
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.mudlej.mjgallery.design.MjGroupRowGap
import com.mudlej.mjgallery.design.MjGroupedRow
import com.mudlej.mjgallery.design.MjShape
import com.mudlej.mjgallery.design.MjShapeIcon
import com.mudlej.mjgallery.design.MjSpacing
import com.mudlej.mjgallery.design.mjGroupPosition

private class WhatsNewChange(val icon: ImageVector, val title: Int, val body: Int)

private val CurrentChanges = listOf(
    WhatsNewChange(Icons.Rounded.Favorite, R.string.settings_whats_new_favorites_title, R.string.settings_whats_new_favorites_body),
    WhatsNewChange(Icons.Rounded.PushPin, R.string.settings_whats_new_pins_title, R.string.settings_whats_new_pins_body),
    WhatsNewChange(Icons.Rounded.CreateNewFolder, R.string.settings_whats_new_shortcuts_title, R.string.settings_whats_new_shortcuts_body),
    WhatsNewChange(Icons.Rounded.SwipeDown, R.string.settings_whats_new_swipe_title, R.string.settings_whats_new_swipe_body),
    WhatsNewChange(Icons.Rounded.Wallpaper, R.string.settings_whats_new_wallpaper_title, R.string.settings_whats_new_wallpaper_body),
    WhatsNewChange(Icons.Rounded.ZoomIn, R.string.settings_whats_new_zoom_title, R.string.settings_whats_new_zoom_body),
    WhatsNewChange(Icons.Rounded.GridView, R.string.settings_whats_new_grids_title, R.string.settings_whats_new_grids_body),
    WhatsNewChange(Icons.Rounded.MoreVert, R.string.settings_whats_new_menus_title, R.string.settings_whats_new_menus_body),
    WhatsNewChange(Icons.Rounded.Build, R.string.settings_whats_new_fixes_title, R.string.settings_whats_new_fixes_body),
)

private val ChangeShapes = listOf(MjShape.COOKIE6, MjShape.CLOVER4, MjShape.COOKIE7, MjShape.PENTAGON)

@Composable
internal fun WhatsNewDialog(versionName: String, onOpenReleases: () -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
        }
        Surface(Modifier.fillMaxSize().testTag("whats-new"), color = MaterialTheme.colorScheme.surface) {
            WhatsNewContent(versionName, onOpenReleases, onClose)
        }
    }
}

@Composable
private fun WhatsNewContent(versionName: String, onOpenReleases: () -> Unit, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
        SettingsHeader(stringResource(R.string.settings_whats_new), onClose)
        LazyColumn(Modifier.testTag("whats-new-list"), contentPadding = SettingsPagePadding) {
            item(key = "version") {
                Text(
                    text = stringResource(R.string.settings_about_version_value, versionName),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = scheme.onPrimaryContainer,
                    modifier = Modifier
                        .padding(vertical = MjSpacing.sm)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer)
                        .padding(horizontal = MjSpacing.md, vertical = MjSpacing.sm),
                )
            }
            item(key = "section") { SettingsSectionTitle(stringResource(R.string.settings_whats_new_section)) }
            itemsIndexed(CurrentChanges, key = { _, change -> change.title }) { index, change ->
                MjGroupedRow(
                    title = stringResource(change.title),
                    supporting = stringResource(change.body),
                    position = mjGroupPosition(index, CurrentChanges.size),
                    modifier = Modifier.padding(top = if (index > 0) MjGroupRowGap else 0.dp),
                    leading = {
                        MjShapeIcon(
                            icon = change.icon,
                            shape = ChangeShapes[index % ChangeShapes.size],
                            container = scheme.secondaryContainer,
                            content = scheme.onSecondaryContainer,
                            size = 44.dp,
                        )
                    },
                )
            }
            item(key = "releases") {
                Column(Modifier.padding(top = MjSpacing.lg), horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(MjSpacing.sm)) {
                    FilledTonalButton(onClick = onOpenReleases, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                        Text(stringResource(R.string.settings_whats_new_releases), Modifier.padding(start = MjSpacing.sm))
                    }
                }
            }
        }
    }
}

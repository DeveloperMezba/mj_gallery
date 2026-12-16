package com.mudlej.mjgallery.feature.settings

import android.text.BidiFormatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mudlej.mjgallery.design.MjGroupPosition
import com.mudlej.mjgallery.design.MjGroupRowGap
import com.mudlej.mjgallery.design.MjGroupedRow
import com.mudlej.mjgallery.design.MjShape
import com.mudlej.mjgallery.design.MjShapeIcon
import com.mudlej.mjgallery.design.MjSizes
import com.mudlej.mjgallery.design.MjSpacing
import com.mudlej.mjgallery.design.mjGroupPosition
import androidx.core.graphics.drawable.toBitmap

@Composable
fun AboutScreen(
    state: AboutState,
    callbacks: AboutCallbacks,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var privacyVisible by rememberSaveable { mutableStateOf(false) }
    var whatsNewVisible by rememberSaveable { mutableStateOf(false) }
    val appTitle = stringResource(R.string.settings_about_section_app)
    val appRows = listOf(
        AboutRow(
            tag = "about-whats-new",
            icon = Icons.Rounded.NewReleases,
            title = stringResource(R.string.settings_whats_new),
            supporting = stringResource(R.string.settings_whats_new_summary),
            onClick = { whatsNewVisible = true },
        ),
        AboutRow(
            tag = "about-privacy",
            icon = Icons.Rounded.Shield,
            title = stringResource(R.string.settings_about_privacy),
            supporting = stringResource(R.string.settings_about_privacy_summary),
            onClick = { privacyVisible = true },
        ),
        AboutRow(
            tag = "about-license",
            icon = Icons.Rounded.Gavel,
            title = stringResource(R.string.settings_about_license),
            supporting = stringResource(R.string.settings_about_license_name),
            external = true,
            onClick = { callbacks.onOpenLink(AboutLink.LICENSE) },
        ),
        AboutRow(
            tag = "about-libraries",
            icon = Icons.AutoMirrored.Rounded.LibraryBooks,
            title = stringResource(R.string.settings_open_source_licenses),
            onClick = callbacks.onOpenLicenses,
        ),
    )
    val helpTitle = stringResource(R.string.settings_about_section_help)
    val helpRows = listOf(
        AboutRow(
            tag = "about-issues",
            icon = Icons.Rounded.BugReport,
            title = stringResource(R.string.settings_about_issues),
            supporting = GITHUB,
            external = true,
            onClick = { callbacks.onOpenLink(AboutLink.ISSUES) },
        ),
        AboutRow(
            tag = "about-source",
            icon = Icons.Rounded.Code,
            title = stringResource(R.string.settings_about_source_code),
            supporting = GITHUB,
            external = true,
            onClick = { callbacks.onOpenLink(AboutLink.SOURCE_CODE) },
        ),
        AboutRow(
            tag = "about-diagnostics",
            icon = Icons.Rounded.Troubleshoot,
            title = stringResource(R.string.settings_diagnostics),
            supporting = stringResource(R.string.settings_diagnostics_summary),
            onClick = callbacks.onOpenDiagnostics,
        ),
    )
    val developerTitle = stringResource(R.string.settings_about_section_developer)
    val developerRows = listOf(
        AboutRow(
            tag = "about-website",
            icon = Icons.Rounded.Language,
            title = stringResource(R.string.settings_about_website),
            supporting = AboutLink.WEBSITE.shownAddress,
            external = true,
            onClick = { callbacks.onOpenLink(AboutLink.WEBSITE) },
        ),
        AboutRow(
            tag = "about-email",
            icon = Icons.Rounded.Email,
            title = stringResource(R.string.settings_about_email),
            supporting = AboutLink.EMAIL.shownAddress,
            external = true,
            onClick = { callbacks.onOpenLink(AboutLink.EMAIL) },
        ),
        AboutRow(
            tag = "about-gitlab",
            icon = ImageVector.vectorResource(R.drawable.settings_gitlab),
            title = GITLAB,
            supporting = AboutLink.GITLAB.shownAddress,
            external = true,
            onClick = { callbacks.onOpenLink(AboutLink.GITLAB) },
        ),
        AboutRow(
            tag = "about-github",
            icon = ImageVector.vectorResource(R.drawable.settings_github),
            title = GITHUB,
            supporting = AboutLink.GITHUB.shownAddress,
            external = true,
            onClick = { callbacks.onOpenLink(AboutLink.GITHUB) },
        ),
    )
    Column(modifier = modifier.fillMaxSize()) {
        SettingsHeader(stringResource(R.string.settings_about), callbacks.onBack)
        val list = rememberLazyListState()
        LaunchedEffect(state.linkFailure) { if (state.linkFailure != null) list.animateScrollToItem(0) }
        LazyColumn(state = list, contentPadding = SettingsPagePadding) {
            state.linkFailure?.let { link ->
                item(key = "link-failure") {
                    SettingsPanel(
                        modifier = Modifier.padding(bottom = MjSpacing.sm).testTag("about-link-failure"),
                        container = scheme.errorContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_about_link_failed, isolate(link.shownAddress)),
                            color = scheme.onErrorContainer,
                        )
                    }
                }
            }
            item(key = "identity") { AboutIdentity(state, callbacks.onCopyVersion) }
            item(key = "gallery-page") {
                AboutCard(
                    tag = "about-gallery-page",
                    icon = Icons.Rounded.Language,
                    title = stringResource(R.string.settings_about_gallery_page),
                    supporting = stringResource(R.string.settings_about_gallery_page_summary),
                    onClick = { callbacks.onOpenLink(AboutLink.GALLERY_PAGE) },
                )
            }
            item(key = "author") {
                AboutCard(
                    tag = "about-author",
                    icon = Icons.Rounded.Person,
                    title = stringResource(R.string.settings_about_author),
                    supporting = stringResource(R.string.settings_about_author_summary),
                    onClick = { callbacks.onOpenLink(AboutLink.AUTHOR) },
                )
            }
            aboutGroup("app", appTitle, appRows)
            aboutGroup("help", helpTitle, helpRows)
            aboutGroup("developer", developerTitle, developerRows)
        }
    }
    if (whatsNewVisible) {
        WhatsNewDialog(state.versionName, {
            whatsNewVisible = false
            callbacks.onOpenLink(AboutLink.RELEASES)
        }) { whatsNewVisible = false }
    }
    if (privacyVisible) {
        AlertDialog(
            onDismissRequest = { privacyVisible = false },
            title = {
                Text(
                    stringResource(R.string.settings_about_privacy),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_about_privacy_text),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .testTag("about-privacy-text"),
                )
            },
            confirmButton = {
                TextButton(onClick = { privacyVisible = false }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.settings_done))
                }
            },
        )
    }
}

@Composable
private fun AboutIdentity(state: AboutState, onCopyVersion: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MjSpacing.md, bottom = MjSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MjSpacing.sm),
    ) {
        AppIcon()
        Text(
            text = isolate(state.appName),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Row(
            modifier = Modifier
                .testTag("about-version")
                .clip(CircleShape)
                .background(scheme.surfaceContainerHigh)
                .clickable(
                    onClickLabel = stringResource(R.string.settings_about_copy_version),
                    role = Role.Button,
                    onClick = onCopyVersion,
                )
                .heightIn(min = MjSizes.minimumTouchTarget)
                .padding(horizontal = MjSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MjSpacing.sm),
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp))
            Text(
                text = stringResource(R.string.settings_about_version_value, isolate(state.versionName)),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = scheme.onSurface,
            )
        }
    }
}

@Composable
private fun AppIcon() {
    val context = LocalContext.current
    val icon = remember(context) {
        context.packageManager.getApplicationIcon(context.packageName).toBitmap(APP_ICON_PIXELS, APP_ICON_PIXELS).asImageBitmap()
    }
    Image(icon, contentDescription = null, modifier = Modifier.size(72.dp))
}

@Composable
private fun AboutCard(tag: String, icon: ImageVector, title: String, supporting: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .padding(top = MjSpacing.sm)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(scheme.secondaryContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(MjSpacing.md)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MjSpacing.md),
    ) {
        MjShapeIcon(icon = icon, shape = MjShape.COOKIE7, container = scheme.onSecondaryContainer,
            content = scheme.secondaryContainer, size = 48.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized, color = scheme.onSecondaryContainer)
            Text(supporting, style = MaterialTheme.typography.bodyMedium, color = scheme.onSecondaryContainer)
        }
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = scheme.onSecondaryContainer)
    }
}

private class AboutRow(
    val tag: String,
    val icon: ImageVector,
    val title: String,
    val supporting: String? = null,
    val external: Boolean = false,
    val onClick: () -> Unit,
)

private fun LazyListScope.aboutGroup(key: String, title: String, rows: List<AboutRow>) {
    item(key = key) { SettingsSectionTitle(title) }
    itemsIndexed(rows, key = { _, row -> row.tag }) { index, row ->
        val scheme = MaterialTheme.colorScheme
        MjGroupedRow(
            title = row.title,
            supporting = row.supporting?.let(::isolate),
            position = mjGroupPosition(index, rows.size),
            modifier = Modifier
                .padding(top = if (index > 0) MjGroupRowGap else 0.dp)
                .testTag(row.tag),
            leading = {
                MjShapeIcon(
                    icon = row.icon,
                    shape = AboutShapes[index % AboutShapes.size],
                    container = scheme.secondaryContainer,
                    content = scheme.onSecondaryContainer,
                    size = 44.dp,
                )
            },
            trailing = {
                if (row.external) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                    )
                } else {
                    SettingsChevron()
                }
            },
            onClick = row.onClick,
        )
    }
}

internal val AboutLink.shownAddress: String
    get() = address.removePrefix("https://").removePrefix("mailto:")

private val AboutShapes = listOf(MjShape.COOKIE6, MjShape.CLOVER4, MjShape.COOKIE7, MjShape.PENTAGON)
private const val GITHUB = "GitHub"
private const val APP_ICON_PIXELS = 256
private const val GITLAB = "GitLab"

private fun isolate(value: String): String = BidiFormatter.getInstance().unicodeWrap(value)

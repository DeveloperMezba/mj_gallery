package com.mudlej.mjgallery.feature.settings

import androidx.compose.runtime.Immutable
import com.mudlej.mjgallery.diagnostics.DiagnosticExportReview
import com.mudlej.mjgallery.domain.navigation.SettingTarget
import com.mudlej.mjgallery.domain.navigation.SettingsPage
import com.mudlej.mjgallery.preferences.AppChoice
import com.mudlej.mjgallery.preferences.AppLocale
import com.mudlej.mjgallery.preferences.AppPalette
import com.mudlej.mjgallery.preferences.AppTheme
import com.mudlej.mjgallery.preferences.AppToggle
import com.mudlej.mjgallery.preferences.CollectionLayout
import com.mudlej.mjgallery.preferences.DoubleTapZoom
import com.mudlej.mjgallery.preferences.GridSetting
import com.mudlej.mjgallery.preferences.MediaGridDensity
import com.mudlej.mjgallery.preferences.MediaGridSurface
import com.mudlej.mjgallery.preferences.TimelineGridColumnChoice
import com.mudlej.mjgallery.preferences.TimelineGridProfile

@Immutable
sealed interface SettingsHubDestination {
    @Immutable
    data class Page(
        val page: SettingsPage,
        val target: SettingTarget? = null,
    ) : SettingsHubDestination

    data object About : SettingsHubDestination
    data object Diagnostics : SettingsHubDestination
}

@Immutable
data class SettingsHubCallbacks(
    val onBack: () -> Unit,
    val onQueryChanged: (String) -> Unit,
    val onClearQuery: () -> Unit,
    val onOpenDestination: (SettingsHubDestination) -> Unit,
)

@Immutable
data class SettingsHubState(val query: String = "")

@Immutable
data class SettingsPageState(
    val page: SettingsPage,
    val target: SettingTarget?,
    val locale: AppLocale,
    val theme: AppTheme,
    val palette: AppPalette,
    val compactTimelineGridColumns: TimelineGridColumnChoice,
    val expandedTimelineGridColumns: TimelineGridColumnChoice,
    val albumContentGridDensity: MediaGridDensity = MediaGridDensity.AUTOMATIC,
    val expandedAlbumContentGridDensity: MediaGridDensity = MediaGridDensity.AUTOMATIC,
    val folderMediaGridDensity: MediaGridDensity = MediaGridDensity.AUTOMATIC,
    val expandedFolderMediaGridDensity: MediaGridDensity = MediaGridDensity.AUTOMATIC,
    val navigationAnimations: Boolean = true,
    val confirmTrash: Boolean = true,
    val askHowToShare: Boolean = true,
    val cleanSharedVideos: Boolean = false,
    val albumsLayout: CollectionLayout = CollectionLayout.GRID,
    val albumsGridDensity: MediaGridDensity = MediaGridDensity.AUTOMATIC,
    val expandedAlbumsGridDensity: MediaGridDensity = MediaGridDensity.AUTOMATIC,
    val toggles: Map<AppToggle, Boolean> = emptyMap(),
    val choices: Map<AppChoice, Enum<*>> = emptyMap(),
    val loading: Boolean = false,
    val updateInProgress: Boolean = false,
    val failureMessage: String? = null,
)

@Immutable
data class SettingsPageCallbacks(
    val onBack: () -> Unit,
    val onSelectLocale: (AppLocale) -> Unit,
    val onSelectTheme: (AppTheme) -> Unit,
    val onSelectPalette: (AppPalette) -> Unit,
    val onSetGrid: (GridSetting) -> Unit = {},
    val onSetNavigationAnimations: (Boolean) -> Unit = {},
    val onSetConfirmTrash: (Boolean) -> Unit = {},
    val onSetAskHowToShare: (Boolean) -> Unit = {},
    val onSetCleanSharedVideos: (Boolean) -> Unit = {},
    val onSetToggle: (AppToggle, Boolean) -> Unit = { _, _ -> },
    val onSelectChoice: (AppChoice, Enum<*>) -> Unit = { _, _ -> },
    val onSetDoubleTap: (Boolean, DoubleTapZoom) -> Unit = { _, _ -> },
    val onRetry: () -> Unit = {},
)
@Immutable
data class AboutState(
    val appName: String,
    val versionName: String,
    val buildIdentifier: String,
    val linkFailure: AboutLink? = null,
)

enum class AboutLink(val address: String) {
    LICENSE("https://github.com/mudlej/mj_gallery/blob/main/LICENSE"),
    SOURCE_CODE("https://github.com/mudlej/mj_gallery"),
    ISSUES("https://github.com/mudlej/mj_gallery/issues"),
    WEBSITE("https://mudlej.com"),
    EMAIL("mailto:mudlej@proton.me"),
    GITLAB("https://gitlab.com/mudlej"),
    GITHUB("https://github.com/mudlej"),
    GALLERY_PAGE("https://mudlej.com/projects/mj-gallery/"),
    AUTHOR("https://mudlej.com/about"),
    RELEASES("https://github.com/mudlej/mj_gallery/releases"),
}

@Immutable
data class AboutCallbacks(
    val onBack: () -> Unit,
    val onOpenLicenses: () -> Unit,
    val onOpenDiagnostics: () -> Unit,
    val onOpenLink: (AboutLink) -> Unit = {},
    val onCopyVersion: () -> Unit = {},
)

sealed interface LicensesContent {
    data object Loading : LicensesContent
    data object Error : LicensesContent
    @Immutable data class Ready(val projects: List<LicenseProject>) : LicensesContent
}

@Immutable
data class LicenseEntry(
    val stableId: String,
    val componentName: String,
    val exactVersionOrRevision: String,
    val copyrightNotice: String,
    val licenseName: String,
    val sourceUrl: String,
    val licenseText: String,
)

@Immutable
data class LicensesState(val content: LicensesContent)

@Immutable
data class LicensesCallbacks(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onOpenLicense: (stableId: String) -> Unit,
)

@Immutable
data class LicenseDetailsCallbacks(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onOpenSource: (sourceUrl: String) -> Unit,
)

sealed interface LicenseDetailsContent {
    data object Loading : LicenseDetailsContent
    data object Error : LicenseDetailsContent
    @Immutable data class Ready(
        val project: LicenseProject,
        val sourceFailure: LicenseSourceFailure? = null,
    ) : LicenseDetailsContent
}

enum class LicenseSourceFailure { NO_HANDLER, SECURITY_REJECTED }

@Immutable
data class LicenseDetailsState(val content: LicenseDetailsContent)

enum class DiagnosticHealth { HEALTHY, DEGRADED, UNAVAILABLE }

@Immutable
data class DiagnosticCount(val label: String, val localizedCount: String)

sealed interface DiagnosticsContent {
    data object Loading : DiagnosticsContent
    @Immutable data class Error(val message: String) : DiagnosticsContent
    @Immutable
    data class Ready(
        val health: DiagnosticHealth,
        val retainedPeriod: String,
        val retainedSize: String,
        val eventCounts: List<DiagnosticCount>,
        val lastExitCategory: String?,
        val clearEnabled: Boolean,
        val exportEnabled: Boolean,
        val actionInProgress: Boolean = false,
        val failureMessage: String? = null,
    ) : DiagnosticsContent
}

@Immutable
data class DiagnosticsState(val content: DiagnosticsContent)

@Immutable
data class DiagnosticsCallbacks(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onClear: () -> Unit,
    val onReviewExport: () -> Unit,
)

enum class DiagnosticExportPhase {
    REVIEW,
    CREATING,
    READY_TO_SHARE,
    VALIDATING_SHARE,
    HANDED_OFF,
    CREATE_FAILED,
    SHARE_FAILED,
    EXITING,
    CLEANUP_FAILED,
    NAVIGATION_FAILED,
}

val DiagnosticExportPhase.mayShare: Boolean
    get() = this == DiagnosticExportPhase.READY_TO_SHARE

@Immutable
data class DiagnosticExportReviewState(
    val review: DiagnosticExportReview,
    val phase: DiagnosticExportPhase,
    val failureMessage: String? = null,
    val cleanupLeftToExpiry: Boolean = false,
)

@Immutable
data class DiagnosticExportReviewCallbacks(
    val onCancel: () -> Unit,
    val onCreateExport: () -> Unit,
    val onRetry: () -> Unit,
    val onLeaveAnyway: () -> Unit,
    val onShare: () -> Unit,
)

enum class SettingsNavigationResult { SUCCEEDED, FAILED }

fun interface SettingsBackNavigation {
    fun request(onResult: (SettingsNavigationResult) -> Unit)
}

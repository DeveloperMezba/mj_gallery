package com.mudlej.mjgallery

import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.mudlej.mjgallery.diagnostics.DIAGNOSTIC_EXPORT_DIRECTORY
import com.mudlej.mjgallery.domain.navigation.AboutRouteDescriptor
import com.mudlej.mjgallery.domain.navigation.DiagnosticExportReviewRouteDescriptor
import com.mudlej.mjgallery.domain.navigation.DiagnosticsRouteDescriptor
import com.mudlej.mjgallery.domain.navigation.SettingTarget
import com.mudlej.mjgallery.domain.navigation.SettingsPage
import com.mudlej.mjgallery.domain.navigation.SettingsPageRouteDescriptor
import com.mudlej.mjgallery.domain.navigation.SettingsRouteDescriptor
import com.mudlej.mjgallery.preferences.TimelineGridColumnChoice
import com.mudlej.mjgallery.preferences.TimelineGridProfile
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InstalledNavigationAndSettingsControlTest {
    private lateinit var fixture: InstalledShellScenarioFixture
    private val ui get() = fixture.ui
    private val shell get() = fixture.shell
    private val activity get() = fixture.activity

    @Before
    fun launchInstalledShell() {
        fixture = InstalledShellScenarioFixture.launch()
    }

    @After
    fun restoreInstalledShell() {
        if (::fixture.isInitialized) fixture.close()
    }

    @Test
    fun rootsRenderTheirInstalledFeatureTitleAndFinalStateAndSecondaryRoutesPop() {
        fixture.assumeNoInheritedMediaAccess()
        ROOTS.forEach { root ->
            ui.clickSelectableText(root)
            ui.waitUntilSelected(root)
            shell.assertRootSurface(root)
        }
        shell.openSettings()
        ui.shell("input swipe ${ui.device.displayWidth / 2} ${ui.device.displayHeight * 3 / 4} " +
            "${ui.device.displayWidth / 2} ${ui.device.displayHeight / 2} 200")
        ui.device.waitForIdle()
        val aboutText = ui.findVisible("About", CONTROL_TIMEOUT_MILLIS)
            ?: throw AssertionError("About did not become visible after scrolling Settings")
        ui.clickableAncestor(aboutText) ?: throw AssertionError("About had no actionable Settings card")
        ui.clickAccessibilityText("About")
        shell.waitForPersistedSecondaryRoute(AboutRouteDescriptor)
        ui.waitForNonSelectableTitle("About")
        assertNotNull("About app identity was not reachable", ui.findWithScrolling("MJ Gallery (Debug)"))
        ui.clickText("Open-source libraries")
        ui.waitForText("Open-source libraries")
        assertFalse("The reviewed inventory remained in a loading state",
            ui.waitForOptionalTextToDisappear("Loading packaged license inventory"))
        ui.device.pressBack()
        ui.waitForNonSelectableTitle("About")
        shell.waitForPersistedSecondaryRoute(AboutRouteDescriptor)
        assertNotNull("Troubleshooting was not reachable from About", ui.findWithScrolling("Troubleshooting"))
        ui.clickText("Troubleshooting")
        ui.waitForText("Clear log")
        ui.waitForNonSelectableTitle("Troubleshooting")
        shell.waitForPersistedSecondaryRoutes(
            listOf(SettingsRouteDescriptor, AboutRouteDescriptor, DiagnosticsRouteDescriptor),
        )
        ui.clickText("Share a report")
        ui.waitForText("Review the report")
        ui.device.pressKeyCode(KeyEvent.KEYCODE_ESCAPE)
        waitForExportReviewToClose()
        ui.waitForText("Clear log")
        ui.clickText("Share a report")
        ui.waitForText("Review the report")
        shell.waitForPersistedSecondaryRoute(DiagnosticExportReviewRouteDescriptor)
        ui.assertTextsReachableInCurrentScroll(
            INCLUDED_EXPORT_ROWS + EXCLUDED_EXPORT_ROWS.take(COLLAPSED_EXCLUDED_EXPORT_ROWS) + "Create report",
        )
        EXCLUDED_EXPORT_ROWS.drop(COLLAPSED_EXCLUDED_EXPORT_ROWS).forEach { row ->
            assertFalse("Collapsed report review already showed '$row'", ui.device.hasObject(By.text(row)))
        }
        ui.clickText("Show all ${EXCLUDED_EXPORT_ROWS.size}")
        ui.assertTextsReachableInCurrentScroll(EXCLUDED_EXPORT_ROWS.drop(COLLAPSED_EXCLUDED_EXPORT_ROWS))
        ui.clickText("Create report")
        ui.waitForText("The report is ready to share.", EXPORT_TIMEOUT_MILLIS)
        ui.assertTextsReachableInCurrentScroll(listOf("Share", "Cancel"))
        ui.clickText("Cancel")
        waitForExportReviewToClose()
        ui.waitForText("Clear log")
        ui.device.pressBack()
        ui.waitForText("MJ Gallery (Debug)")
        shell.waitForPersistedSecondaryRoute(AboutRouteDescriptor)
        ui.device.pressKeyCode(KeyEvent.KEYCODE_ESCAPE)
        ui.waitForText("Settings")
        ui.device.pressBack()
        ui.waitUntilSelected("Trash")
        assertEquals(DEBUG_PACKAGE, ui.device.currentPackageName)
        ui.device.pressKeyCode(KeyEvent.KEYCODE_ESCAPE)
        ui.waitUntilSelected("Trash")
        shell.assertRootSurface("Trash")
        ui.clickSelectableText("Memories")
        shell.assertRootSurface("Memories")
        activity.recreate()
        ui.waitUntilSelected("Memories")
        shell.assertRootSurface("Memories")
        ROOTS.forEachIndexed { index, root ->
            if (index > 0) {
                activity.launch()
                ui.waitForRootNavigation()
            }
            ui.clickSelectableText(root)
            ui.waitUntilSelected(root)
            shell.assertRootSurface(root)
            ui.device.pressBack()
            assertTrue("System Back at the $root root did not finish the installed activity",
                ui.device.wait(Until.gone(By.pkg(DEBUG_PACKAGE)), CONTROL_TIMEOUT_MILLIS))
        }
    }

    @Test
    fun diagnosticExportRetainsAcrossRecreationAndCommittedBackPathsCleanWhileCancelledGestureDoesNothing() {
        val directory = File(ui.instrumentation.targetContext.cacheDir, DIAGNOSTIC_EXPORT_DIRECTORY)
        directory.listFiles().orEmpty().forEach { file ->
            assertTrue("Could not clear prior diagnostic export ${file.name}", file.delete())
        }
        shell.openTroubleshooting()
        ui.clickText("Share a report")
        shell.createReadyDiagnosticExport()
        val retainedFile = shell.requireSingleDiagnosticExport(directory)
        activity.recreate()
        ui.waitForText("The report is ready to share.", EXPORT_TIMEOUT_MILLIS)
        assertTrue("Ready export was lost during Activity recreation", retainedFile.isFile)
        shell.injectCancelledBackGesture()
        ui.device.waitForIdle()
        ui.waitForText("The report is ready to share.")
        assertTrue("Cancelled Back gesture deleted the export", retainedFile.isFile)
        listOf(
            { ui.device.pressBack() },
            { ui.device.pressKeyCode(KeyEvent.KEYCODE_ESCAPE) },
            { ui.clickText("Cancel") },
            { ui.device.pressBack() },
        ).forEachIndexed { index, exit ->
            exit()
            ui.waitForText("Clear log")
            assertTrue("Committed export exit $index did not clean the export", directory.listFiles().isNullOrEmpty())
            if (index < 3) {
                ui.clickText("Share a report")
                shell.createReadyDiagnosticExport()
            }
        }
    }

    @Test
    fun packagedLicenseRuntimeOpensExactGeneratedDetailsAndRetainsThemAcrossRecreation() {
        shell.openSettings()
        val about = ui.findWithScrolling("About") ?: throw AssertionError("About was not reachable")
        ui.clickableAncestor(about)?.click() ?: throw AssertionError("About had no actionable Settings card")
        ui.waitForText("About")
        ui.clickText("Open-source libraries")
        ui.waitForText("AndroidX Activity", EXPORT_TIMEOUT_MILLIS)
        ui.clickText("AndroidX Activity")
        ui.waitForText("Version or revision")
        assertNotNull("Exact generated version was absent", ui.findWithScrolling("1.13.0"))
        assertNotNull("Generated parts were absent", ui.findWithScrolling("Included parts"))
        assertNotNull("Generated part was absent", ui.device.findObject(By.textContains("activity-compose")))
        assertNotNull("Generated license name was absent", ui.findWithScrolling("Apache-2.0"))
        assertNotNull("Generated source URL was absent",
            ui.findWithScrolling("https://android.googlesource.com/platform/frameworks/support/"))
        activity.recreate()
        ui.waitForText("AndroidX Activity")
        assertNotNull("License details reloaded incorrectly after recreation", ui.findWithScrolling("1.13.0"))
    }

    @Test
    fun settingsHubSearchSubpagesAndGridProfilesPersistAcrossRecreation() {
        val store = activity.preferenceStore()
        runBlocking {
            store.updateTimelineGridColumns(TimelineGridProfile.COMPACT, TimelineGridColumnChoice.AUTOMATIC)
                .onLeft { throw AssertionError("Could not reset compact grid: $it") }
            store.updateTimelineGridColumns(TimelineGridProfile.EXPANDED, TimelineGridColumnChoice.AUTOMATIC)
                .onLeft { throw AssertionError("Could not reset expanded grid: $it") }
        }
        shell.waitForGridPreferences(TimelineGridColumnChoice.AUTOMATIC, TimelineGridColumnChoice.AUTOMATIC)
        shell.openSettings()
        LANDING_ROWS.forEach { row ->
            assertNotNull("Settings landing did not list $row", ui.findWithScrolling(row))
        }
        assertFalse("Troubleshooting was listed on the Settings landing", ui.device.hasObject(By.text("Troubleshooting")))
        shell.openSettings()
        ui.waitForText("General")
        assertFalse(ui.device.hasObject(By.text("App language")))
        assertFalse(ui.device.hasObject(By.text("Timeline")))
        assertFalse(ui.device.hasObject(By.text("Timeline grid")))
        shell.setSettingsSearchQuery("Timeline", "Timeline", "General")
        ui.waitForText("Browsing")
        shell.setSettingsSearchQuery("folded", "Timeline", "General")
        ui.waitForText("Browsing")
        assertFalse("Search results were mixed with landing categories", ui.device.hasObject(By.text("General")))
        ui.waitForAnyActionableText("Timeline").click()
        shell.waitForFocusedText("Timeline")
        ui.waitForNonSelectableTitle("Browsing")
        shell.waitForPersistedSecondaryRoute(SettingsPageRouteDescriptor(SettingTarget.COMPACT_GRID, SettingsPage.BROWSING))
        ui.device.pressBack()
        ui.waitForText("Timeline")
        assertFalse(ui.device.hasObject(By.text("General")))
        activity.recreate()
        ui.waitForText("Timeline")
        assertFalse(ui.device.hasObject(By.text("General")))
        ui.device.pressBack()
        ui.waitForText("General")
        ui.device.pressBack()
        ui.waitForRootNavigation()
        shell.openSettings()
        shell.setSettingsSearchQuery("folded", "Timeline", "General")
        shell.clickSettingsBackButton("Back")
        ui.waitForText("General")
        shell.clickSettingsBackButton("Back")
        ui.waitForRootNavigation()
        shell.openSettings()
        shell.openBrowsingFromSettingsHub()
        shell.openGridDialog("Timeline")
        ui.waitForText("Narrow screens")
        shell.setGridSlider("Narrow screens", 1f, "5 columns")
        shell.setGridSlider("Wide screens", 1f, "10 columns")
        shell.closeGridDialog()
        shell.waitForGridPreferences(TimelineGridColumnChoice.FIVE, TimelineGridColumnChoice.TEN)
        activity.recreate()
        ui.waitForText("Narrow: 5 · Wide: 10")
        activity.closeActivity()
        activity.launch()
        assertNotNull("The Timeline grid row was not reachable after relaunch", ui.findWithScrolling("Narrow: 5 · Wide: 10"))
        shell.openGridDialog("Timeline")
        shell.setGridSlider("Narrow screens", 0f, "Automatic")
        shell.closeGridDialog()
        shell.waitForGridPreferences(TimelineGridColumnChoice.AUTOMATIC, TimelineGridColumnChoice.TEN)
        ui.device.pressBack()
        ui.waitForText("Settings")
        ui.waitForAnyActionableText("General").click()
        ui.waitForAnyActionableText("App language").click()
        ui.waitForAnySelectableText("العربية").click()
        activity.awaitResumed()
        ui.waitForText("لغة التطبيق")
        ui.device.pressBack()
        ui.waitForText("الإعدادات")
        shell.setSettingsSearchQuery("المخطط الزمني", "المخطط الزمني", "عام")
        ui.waitForText("التصفح")
        shell.setSettingsSearchQuery("مطوي", "المخطط الزمني", "عام")
        ui.waitForText("التصفح")
        assertFalse("نتائج البحث اختلطت بفئات الإعدادات", ui.device.hasObject(By.text("عام")))
        ui.waitForAnyActionableText("المخطط الزمني").click()
        shell.waitForFocusedText("المخطط الزمني")
        ui.device.pressKeyCode(KeyEvent.KEYCODE_ESCAPE)
        ui.waitForText("المخطط الزمني")
        ui.device.pressKeyCode(KeyEvent.KEYCODE_ESCAPE)
        ui.waitForText("عام")
        ui.device.pressKeyCode(KeyEvent.KEYCODE_ESCAPE)
        ui.waitForRootNavigation("الوجهات الرئيسية")
    }

    private fun waitForExportReviewToClose() = assertTrue("Diagnostic export review did not close",
        ui.automation.awaitFreshTree(CONTROL_TIMEOUT_MILLIS) { !ui.device.hasObject(By.text("Review the report")) })

    private companion object {
        const val COLLAPSED_EXCLUDED_EXPORT_ROWS = 5
        val LANDING_ROWS = listOf("General", "Appearance", "Browsing", "Sharing", "About")
    }
}

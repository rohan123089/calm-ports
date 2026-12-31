package com.rohan.calmports.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionPolicyTest {
    private val own = "com.rohan.calmports"
    private val homes = setOf("com.google.android.apps.nexuslauncher")
    private val whatsapp = "com.whatsapp"

    @Test fun theDeleteQuestionIsNotAnAppAModeCanStop() {
        assertTrue(SessionPolicy.isTransientSystemPackage("com.google.android.packageinstaller"))
        assertTrue(SessionPolicy.isTransientSystemPackage("com.android.packageinstaller"))
    }

    @Test fun waitsWhileTargetIsStillLaunching() {
        assertEquals(
            ForegroundAction.WaitForLaunch,
            SessionPolicy.decide(
                targetPackage = whatsapp,
                topPackage = "com.google.android.apps.nexuslauncher",
                ownPackage = own,
                homePackages = homes,
                seenTarget = false,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
            ),
        )
    }

    @Test fun endsSessionWhenReturningHomeOrRecents() {
        assertEquals(
            ForegroundAction.EndSession,
            SessionPolicy.decide(
                targetPackage = whatsapp,
                topPackage = "com.google.android.apps.nexuslauncher",
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
            ),
        )
    }

    @Test fun endsSessionWhenSwitchingToAnotherApp() {
        assertEquals(
            ForegroundAction.EndSession,
            SessionPolicy.decide(
                targetPackage = whatsapp,
                topPackage = "com.android.chrome",
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
            ),
        )
    }

    @Test fun hidesOverlayForTransientShareScreenshotAndPermissionDialogs() {
        listOf(
            "com.android.systemui",
            "com.android.intentresolver",
            "com.google.android.markup",
            "com.google.android.permissioncontroller",
            "com.google.android.photopicker",
        ).forEach { pkg ->
            assertEquals(
                pkg,
                ForegroundAction.HideTemporarily,
                SessionPolicy.decide(
                    targetPackage = whatsapp,
                    topPackage = pkg,
                    ownPackage = own,
                    homePackages = homes,
                    seenTarget = true,
                    isProjecting = true,
                    isSplitScreen = false,
                    hasBlockingSystemWindow = false,
                    isSafetyBlocked = pkg.contains("permission") || pkg.contains("systemui"),
                ),
            )
        }
    }

    @Test fun showsPillForSensitiveNonTransientScreen() {
        assertEquals(
            ForegroundAction.ShowPill,
            SessionPolicy.decide(
                targetPackage = whatsapp,
                topPackage = "com.android.settings",
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = true,
            ),
        )
    }

    @Test fun showsPillInSplitScreenAndRestoresCalmWhenSingleApp() {
        assertEquals(
            ForegroundAction.ShowPill,
            SessionPolicy.decide(
                targetPackage = whatsapp,
                topPackage = whatsapp,
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = true,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
            ),
        )
        assertEquals(
            ForegroundAction.ShowCalm,
            SessionPolicy.decide(
                targetPackage = whatsapp,
                topPackage = whatsapp,
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
            ),
        )
    }

    @Test fun hidesOverlayForBlockingSystemWindow() {
        assertEquals(
            ForegroundAction.HideTemporarily,
            SessionPolicy.decide(
                targetPackage = whatsapp,
                topPackage = whatsapp,
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = true,
                isSafetyBlocked = false,
            ),
        )
    }

    @Test fun detectsSplitScreenAndIgnoresSingleOrTinyWindows() {
        val top = WindowRect(0, 0, 1080, 1180)
        val bottom = WindowRect(0, 1200, 1080, 2400)
        val pip = WindowRect(700, 1800, 1050, 2050)
        assertTrue(SessionPolicy.isMultiWindow(listOf(top, bottom), 1080, 2400))
        assertFalse(SessionPolicy.isMultiWindow(listOf(WindowRect(0, 0, 1080, 2400)), 1080, 2400))
        assertFalse(SessionPolicy.isMultiWindow(listOf(WindowRect(0, 0, 1080, 2400), pip), 1080, 2400))
        assertFalse(SessionPolicy.isMultiWindow(listOf(top, top), 1080, 2400))
    }

    @Test fun detectsNotificationShadeAndActiveDialogButIgnoresSystemBars() {
        val statusBar = WindowRect(0, 0, 1080, 100)
        val navBar = WindowRect(0, 2320, 1080, 2400)
        val volumeSlider = WindowRect(950, 600, 1060, 1100, focused = false, active = false)
        val shade = WindowRect(0, 0, 1080, 2200)
        val powerMenu = WindowRect(100, 600, 980, 1200, focused = true, active = true)
        assertFalse(SessionPolicy.isBlockingSystemWindow(statusBar, 1080, 2400))
        assertFalse(SessionPolicy.isBlockingSystemWindow(navBar, 1080, 2400))
        assertFalse(SessionPolicy.isBlockingSystemWindow(volumeSlider, 1080, 2400))
        assertTrue(SessionPolicy.isBlockingSystemWindow(shade, 1080, 2400))
        assertTrue(SessionPolicy.isBlockingSystemWindow(powerMenu, 1080, 2400))
    }

    @Test fun hidesOverlayWhenPipOrFloatingVideoIsVisibleAndRestoresWhenClosed() {
        assertEquals(
            ForegroundAction.HideTemporarily,
            SessionPolicy.decide(
                targetPackage = whatsapp,
                topPackage = whatsapp,
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
                hasFloatingVideo = true,
            ),
        )
        assertEquals(
            ForegroundAction.HideTemporarily,
            SessionPolicy.decide(
                targetPackage = whatsapp,
                topPackage = "com.google.android.apps.nexuslauncher",
                ownPackage = own,
                homePackages = homes,
                seenTarget = false,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
                hasFloatingVideo = true,
            ),
        )
        assertEquals(
            ForegroundAction.EndSession,
            SessionPolicy.decide(
                targetPackage = whatsapp,
                topPackage = "com.google.android.apps.nexuslauncher",
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
                hasFloatingVideo = true,
            ),
        )
        assertEquals(
            ForegroundAction.ShowCalm,
            SessionPolicy.decide(
                targetPackage = whatsapp,
                topPackage = whatsapp,
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
                hasFloatingVideo = false,
            ),
        )
    }

    @Test fun detectsFloatingVideoOverlayAndIgnoresTinyOrFullScreenOverlays() {
        val youtubePip = WindowRect(560, 1720, 1040, 1990) // ~44% wide, ~11% tall (landscape 16:9)
        val whatsappCall = WindowRect(620, 1400, 1040, 2000) // portrait mini-window
        val edgeHandle = WindowRect(1040, 800, 1080, 1200) // thin side handle
        val fullDimmer = WindowRect(0, 0, 1080, 2400) // full-screen dimmer/tint
        assertTrue(SessionPolicy.isFloatingOverlay(youtubePip, 1080, 2400))
        assertTrue(SessionPolicy.isFloatingOverlay(whatsappCall, 1080, 2400))
        assertFalse(SessionPolicy.isFloatingOverlay(edgeHandle, 1080, 2400))
        assertFalse(SessionPolicy.isFloatingOverlay(fullDimmer, 1080, 2400))
    }

    @Test fun neverInterceptsPixelRecentsAsAppDrawer() {
        assertTrue(SessionPolicy.shouldInterceptPixelDrawer(setOf("apps_view")))
        assertTrue(SessionPolicy.shouldInterceptPixelDrawer(setOf("search_container_all_apps")))
        assertFalse(SessionPolicy.shouldInterceptPixelDrawer(setOf("apps_view", "overview_panel")))
        assertFalse(SessionPolicy.shouldInterceptPixelDrawer(setOf("search_container_all_apps", "action_screenshot")))
        assertFalse(SessionPolicy.shouldInterceptPixelDrawer(setOf("overview_actions_view", "task_view")))
        assertFalse(SessionPolicy.shouldInterceptPixelDrawer(emptySet()))
    }

    @Test fun redirectsPixelHomeWithoutHijackingRecentsDrawerOrSettings() {
        val launcherCls = "com.google.android.apps.nexuslauncher.NexusLauncherActivity"
        val settingsCls = "com.google.android.apps.nexuslauncher.SettingsActivity"

        // Home screen with redirect enabled -> OpenHome.
        assertEquals(
            SessionPolicy.PixelLauncherAction.OpenHome,
            SessionPolicy.pixelLauncherAction(
                visibleIds = setOf("workspace", "hotseat"),
                isWindowStateChanged = true,
                eventClassName = launcherCls,
                swipeOpensSearch = false,
                redirectHome = true,
            ),
        )
        // Content-changed event with generic FrameLayout class -> still OpenHome.
        assertEquals(
            SessionPolicy.PixelLauncherAction.OpenHome,
            SessionPolicy.pixelLauncherAction(
                visibleIds = setOf("workspace"),
                isWindowStateChanged = false,
                eventClassName = "android.widget.FrameLayout",
                swipeOpensSearch = true,
                redirectHome = true,
            ),
        )
        // Redirect disabled -> None on Home.
        assertEquals(
            SessionPolicy.PixelLauncherAction.None,
            SessionPolicy.pixelLauncherAction(
                visibleIds = setOf("workspace", "hotseat"),
                isWindowStateChanged = true,
                eventClassName = launcherCls,
                swipeOpensSearch = true,
                redirectHome = false,
            ),
        )
        // Overview / Recents visible alongside workspace -> NEVER redirect.
        assertEquals(
            SessionPolicy.PixelLauncherAction.None,
            SessionPolicy.pixelLauncherAction(
                visibleIds = setOf("workspace", "overview_panel"),
                isWindowStateChanged = true,
                eventClassName = launcherCls,
                swipeOpensSearch = true,
                redirectHome = true,
            ),
        )
        assertEquals(
            SessionPolicy.PixelLauncherAction.None,
            SessionPolicy.pixelLauncherAction(
                visibleIds = setOf("hotseat", "task_view"),
                isWindowStateChanged = false,
                eventClassName = null,
                swipeOpensSearch = true,
                redirectHome = true,
            ),
        )
        // App drawer open -> OpenSearch if swipe enabled, else leave drawer alone.
        assertEquals(
            SessionPolicy.PixelLauncherAction.OpenSearch,
            SessionPolicy.pixelLauncherAction(
                visibleIds = setOf("workspace", "apps_view"),
                isWindowStateChanged = false,
                eventClassName = null,
                swipeOpensSearch = true,
                redirectHome = true,
            ),
        )
        assertEquals(
            SessionPolicy.PixelLauncherAction.None,
            SessionPolicy.pixelLauncherAction(
                visibleIds = setOf("workspace", "apps_view"),
                isWindowStateChanged = false,
                eventClassName = null,
                swipeOpensSearch = false,
                redirectHome = true,
            ),
        )
        // Pixel Launcher secondary activity (e.g. Settings) -> NEVER redirect.
        assertEquals(
            SessionPolicy.PixelLauncherAction.None,
            SessionPolicy.pixelLauncherAction(
                visibleIds = setOf("workspace"),
                isWindowStateChanged = true,
                eventClassName = settingsCls,
                swipeOpensSearch = true,
                redirectHome = true,
            ),
        )
        // No workspace/hotseat visible -> None.
        assertEquals(
            SessionPolicy.PixelLauncherAction.None,
            SessionPolicy.pixelLauncherAction(
                visibleIds = emptySet(),
                isWindowStateChanged = true,
                eventClassName = launcherCls,
                swipeOpensSearch = true,
                redirectHome = true,
            ),
        )
    }

    @Test fun keepsPixelDrawerSessionAliveWhileDrawerVisibleAndEndsOnHome() {
        val launcher = SessionPolicy.PIXEL_LAUNCHER_PACKAGE
        // Drawer visible -> keep projecting calm overlay.
        assertEquals(
            ForegroundAction.ShowCalm,
            SessionPolicy.decide(
                targetPackage = launcher,
                topPackage = launcher,
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
                allowHomeAsTarget = true,
                drawerVisible = true,
            ),
        )
        // Drawer dismissed (only home workspace left) -> EndSession.
        assertEquals(
            ForegroundAction.EndSession,
            SessionPolicy.decide(
                targetPackage = launcher,
                topPackage = launcher,
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
                allowHomeAsTarget = true,
                drawerVisible = false,
            ),
        )
    }

    @Test fun handsOffFromSearchToCalmAppOrGoogleSearchAndEndsForNonCalmApps() {
        val google = SessionPolicy.GOOGLE_SEARCH_PACKAGE
        val calmApps = setOf(whatsapp, google)

        // From Google Search -> tapping a calm app hands off directly.
        assertEquals(
            ForegroundAction.Handoff,
            SessionPolicy.decide(
                targetPackage = google,
                topPackage = whatsapp,
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
                calmAppPackages = calmApps,
            ),
        )
        // From Google Search -> tapping a non-calm browser ends session cleanly.
        assertEquals(
            ForegroundAction.EndSession,
            SessionPolicy.decide(
                targetPackage = google,
                topPackage = "com.android.chrome",
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
                calmAppPackages = calmApps,
            ),
        )
        // From Pixel drawer -> tapping Google Search bar hands off instead of hiding temporarily.
        assertEquals(
            ForegroundAction.Handoff,
            SessionPolicy.decide(
                targetPackage = SessionPolicy.PIXEL_LAUNCHER_PACKAGE,
                topPackage = google,
                ownPackage = own,
                homePackages = homes,
                seenTarget = true,
                isProjecting = true,
                isSplitScreen = false,
                hasBlockingSystemWindow = false,
                isSafetyBlocked = false,
                allowHomeAsTarget = true,
                drawerVisible = true,
                calmAppPackages = calmApps,
            ),
        )
    }

    @Test fun detectsInAppBrowserLensAndVoiceSoOverlayStepsAside() {
        assertTrue(SessionPolicy.isInAppBrowserOrMedia("org.chromium.chrome.browser.customtabs.CustomTabActivity"))
        assertTrue(SessionPolicy.isInAppBrowserOrMedia("com.google.android.apps.search.lens.LensActivity"))
        assertTrue(SessionPolicy.isInAppBrowserOrMedia("com.google.android.apps.search.voice.VoiceSearchActivity"))
        assertTrue(SessionPolicy.isInAppBrowserOrMedia("android.widget.FrameLayout", setOf("com.android.chrome:id/url_bar")))
        assertTrue(SessionPolicy.isInAppBrowserOrMedia("android.widget.FrameLayout", setOf("custom_tabs_toolbar")))
        assertFalse(SessionPolicy.isInAppBrowserOrMedia("com.google.android.googlequicksearchbox.SearchActivity", setOf("search_box", "results_list")))
        assertFalse(SessionPolicy.isInAppBrowserOrMedia("com.google.android.apps.search.assistant.surfaces.EntryActivity", setOf("lens_icon", "voice_search_view", "web_view_container")))
    }
}

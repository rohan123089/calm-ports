package com.rohan.calmports.service

/** Plain screen bounds used by [SessionPolicy] so multi-window checks stay unit-testable. */
data class WindowRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val focused: Boolean = false,
    val active: Boolean = false,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

/** What [Session] should do with its overlay after inspecting the live window stack. */
enum class ForegroundAction {
    WaitForLaunch,
    ShowCalm,
    ShowPill,
    HideTemporarily,
    Handoff,
    EndSession,
}

/** Pure rules keeping Pixel Recents, multitasking, split screen, screenshots and system dialogs usable. */
object SessionPolicy {
    /**
     * System UI, pickers, share sheets, screenshot editors and permission prompts that appear on top
     * of a calm app temporarily. The overlay hides completely while one is up and restores afterward.
     */
    private val transientSystemPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.intentresolver",
        "com.google.android.markup",
        "com.android.markup",
        "com.google.android.providers.media.module",
        "com.android.providers.media.module",
        "com.google.android.photopicker",
        "com.android.photopicker",
        "com.google.android.documentsui",
        "com.android.documentsui",
        // Asks before an app is archived, deleted or installed. A mode must not close the question.
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.google.android.googlequicksearchbox",
        "com.google.android.gms",
    )

    fun isTransientSystemPackage(packageName: String): Boolean =
        packageName in transientSystemPackages

    /**
     * True when two or more substantial application windows are visible at once (split screen or
     * freeform multi-window), so the overlay should step aside instead of covering both apps.
     */
    fun isMultiWindow(appBounds: List<WindowRect>, screenWidth: Int, screenHeight: Int): Boolean {
        if (screenWidth <= 0 || screenHeight <= 0) return false
        val minW = (screenWidth * 0.25f).toInt()
        val minH = (screenHeight * 0.20f).toInt()
        val substantial = appBounds.filter { it.width >= minW && it.height >= minH }
        if (substantial.size < 2) return false
        val distinctRegions = substantial
            .map { listOf(it.left / 40, it.top / 40, it.width / 40, it.height / 40) }
            .distinct()
        return distinctRegions.size >= 2
    }

    /**
     * True when a system window above the target app is big enough to be the notification shade,
     * Quick Settings, power menu or an active system dialog (ignoring thin status/navigation bars
     * and tiny unfocused volume pips).
     */
    fun isBlockingSystemWindow(rect: WindowRect, screenWidth: Int, screenHeight: Int): Boolean {
        if (screenWidth <= 0 || screenHeight <= 0) return false
        val largeOverlay = rect.height >= screenHeight * 0.35f && rect.width >= screenWidth * 0.50f
        val activeDialog = (rect.focused || rect.active) &&
            rect.height >= screenHeight * 0.12f && rect.width >= screenWidth * 0.25f
        return largeOverlay || activeDialog
    }

    /**
     * True when a non-Calm-Ports `TYPE_APPLICATION_OVERLAY` window is shaped like a floating video
     * call or mini-player (ignoring tiny edge strips/handles and full-screen dimmers).
     */
    fun isFloatingOverlay(rect: WindowRect, screenWidth: Int, screenHeight: Int): Boolean {
        if (screenWidth <= 0 || screenHeight <= 0) return false
        val wOk = rect.width >= screenWidth * 0.18f && rect.width <= screenWidth * 0.90f
        val hOk = rect.height >= screenHeight * 0.10f && rect.height <= screenHeight * 0.70f
        return wOk && hOk
    }

    fun decide(
        targetPackage: String,
        topPackage: String,
        ownPackage: String,
        homePackages: Set<String>,
        seenTarget: Boolean,
        isProjecting: Boolean,
        isSplitScreen: Boolean,
        hasBlockingSystemWindow: Boolean,
        isSafetyBlocked: Boolean,
        hasFloatingVideo: Boolean = false,
        allowHomeAsTarget: Boolean = false,
        drawerVisible: Boolean = false,
        calmAppPackages: Set<String> = emptySet(),
    ): ForegroundAction {
        val isHomeTarget = allowHomeAsTarget && topPackage == targetPackage && topPackage in homePackages
        if (topPackage == ownPackage || (topPackage in homePackages && !isHomeTarget)) {
            if (seenTarget) return ForegroundAction.EndSession
            return if (hasFloatingVideo) ForegroundAction.HideTemporarily else ForegroundAction.WaitForLaunch
        }
        // When projecting Pixel Launcher's swipe-up drawer directly, close as soon as the drawer closes.
        if (isHomeTarget && seenTarget && !drawerVisible) {
            return ForegroundAction.EndSession
        }
        // TYPE_ACCESSIBILITY_OVERLAY sits above PiP and floating call windows, so step completely
        // out of the way whenever a PiP or floating video-call window is visible.
        if (hasFloatingVideo) return ForegroundAction.HideTemporarily
        if (hasBlockingSystemWindow) return ForegroundAction.HideTemporarily
        if (isSplitScreen) return ForegroundAction.ShowPill
        if (topPackage != targetPackage) {
            if (!seenTarget) return ForegroundAction.WaitForLaunch
            if (isTransientSystemPackage(topPackage)) {
                // Inside a Pixel drawer session, tapping a Google search bar / result transfers to Google Search.
                if (allowHomeAsTarget && topPackage == GOOGLE_SEARCH_PACKAGE && topPackage in calmAppPackages) {
                    return ForegroundAction.Handoff
                }
                return ForegroundAction.HideTemporarily
            }
            // Sensitive screen launched inside the current flow: show it untouched with a way back.
            if (isSafetyBlocked) return ForegroundAction.ShowPill
            // Tapping a calm app (e.g. from Search) transfers straight into its calm session.
            if (topPackage in calmAppPackages) return ForegroundAction.Handoff
            // User switched to another app (Recents, quick-switch pill, or an external link): step out cleanly.
            return ForegroundAction.EndSession
        }
        return if (isProjecting) ForegroundAction.ShowCalm else ForegroundAction.ShowPill
    }

    /** Google app package backing the Search widget engine. */
    const val GOOGLE_SEARCH_PACKAGE = "com.google.android.googlequicksearchbox"

    private val MEDIA_OR_BROWSER_CLASSES = listOf(
        "customtabactivity",
        "customtabs",
        "lensactivity",
        "voicesearchactivity",
        "speechactivity",
        "cameraactivity",
    )

    private val MEDIA_OR_BROWSER_IDS = listOf(
        "url_bar",
        "custom_tabs_toolbar",
        "custom_tabs_close",
        "cct_url_bar",
    )

    /**
     * True when Google Search has transitioned into a separate in-app browser / Custom Tab,
     * Lens camera viewfinder, or voice listening activity, so the calm overlay should step aside
     * to the pill. Avoids broad substrings (like "lens_", "assist", "web_view") that appear
     * inside the Google Search bar itself.
     */
    fun isInAppBrowserOrMedia(className: String?, viewIds: Set<String> = emptySet()): Boolean {
        val cls = className?.lowercase().orEmpty()
        if (cls.isNotEmpty() && MEDIA_OR_BROWSER_CLASSES.any { it in cls }) return true
        return viewIds.any { id ->
            val lower = id.substringAfterLast('/').lowercase()
            MEDIA_OR_BROWSER_IDS.any { lower == it || lower.startsWith("${it}_") }
        }
    }

    /** Pixel Launcher view ids for the all-apps drawer, Home screen, and Overview / Recents. */
    const val PIXEL_LAUNCHER_PACKAGE = "com.google.android.apps.nexuslauncher"
    val HOME_IDS = listOf("workspace", "hotseat")
    val DRAWER_IDS = listOf("apps_view", "apps_list_view", "search_container_all_apps")
    val OVERVIEW_IDS = listOf(
        "overview_panel",
        "overview_actions_view",
        "clear_all",
        "snapshot",
        "task_view",
        "action_screenshot",
        "action_select",
        "action_split",
        "recents_view",
    )

    enum class PixelLauncherAction {
        None,
        OpenSearch,
        OpenHome,
    }

    /**
     * Only treat the Pixel launcher hierarchy as the app drawer if no Overview / Recents element
     * is visible, so swiping up to switch apps or tap Screenshot is never hijacked.
     */
    fun shouldInterceptPixelDrawer(visibleIds: Set<String>): Boolean {
        if (visibleIds.any { it in OVERVIEW_IDS }) return false
        return visibleIds.any { it in DRAWER_IDS }
    }

    /**
     * Decide whether to leave Pixel Launcher alone, open Calm ports Search (app drawer swipe),
     * or open Calm ports Home over Pixel Launcher's Home screen (keeping native Pixel gestures
     * and Picture-in-Picture working).
     */
    fun pixelLauncherAction(
        visibleIds: Set<String>,
        isWindowStateChanged: Boolean,
        eventClassName: String?,
        swipeOpensSearch: Boolean,
        redirectHome: Boolean,
    ): PixelLauncherAction {
        if (visibleIds.any { it in OVERVIEW_IDS }) return PixelLauncherAction.None
        if (visibleIds.any { it in DRAWER_IDS }) {
            return if (swipeOpensSearch) PixelLauncherAction.OpenSearch else PixelLauncherAction.None
        }
        if (!redirectHome) return PixelLauncherAction.None
        if (isWindowStateChanged && eventClassName != null) {
            if (eventClassName.startsWith("$PIXEL_LAUNCHER_PACKAGE.") &&
                !eventClassName.endsWith(".NexusLauncherActivity") &&
                !eventClassName.endsWith(".Launcher")
            ) {
                return PixelLauncherAction.None
            }
        }
        return if (visibleIds.any { it in HOME_IDS }) PixelLauncherAction.OpenHome else PixelLauncherAction.None
    }
}

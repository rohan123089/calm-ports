package com.rohan.calmports.setup

import androidx.compose.runtime.Composable
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen

/**
 * Shown instead of silently opening the real app when an app is marked calm but the Accessibility
 * service is not running. [switchedOn] is what Android Settings says, which can disagree.
 */
@Composable
fun CalmOffContent(
    appLabel: String,
    switchedOn: Boolean,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onAppInfo: () -> Unit,
    onOpenNormally: () -> Unit,
) {
    Screen {
        Header("$appLabel can't open calmly", onBack = onBack)
        Rule()
        Note(
            if (switchedOn) "Accessibility is on for Calm ports but not running. Switch it off and on again."
            else "Calm ports needs Accessibility to show another app as calm text.",
        )
        ListRow("Open Accessibility settings", onClick = onSettings)
        if (!switchedOn) {
            ListRow(
                "Greyed out?",
                detail = "Open App info, tap the three-dot menu, choose Allow restricted settings.",
                color = Calm.Quiet,
                onClick = onAppInfo,
            )
        }
        ListRow("Open $appLabel normally", color = Calm.Quiet, onClick = onOpenNormally)
    }
}

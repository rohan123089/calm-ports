// Derived from HarlenPostill/Sidekit (MIT), app/.../apps/sideport/service/OverlayHost.kt, commit
// d0d3fd33ca74c24cd0cb6a04a5145fcd385387c6. Rewritten for calm-ports: one window, our own theme,
// no keypad or pill. The technique is Sidekit's: a full-screen TYPE_ACCESSIBILITY_OVERLAY window,
// not focusable unless there are text fields, with the lifecycle owners Compose normally gets from
// an activity. See PARTS.md.
package com.rohan.calmports.service

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.rohan.calmports.ui.CalmPill
import com.rohan.calmports.ui.CalmTheme
import com.rohan.calmports.ui.CalmScreen

class OverlayHost(private val context: Context, private val session: Session) :
    LifecycleOwner,
    SavedStateRegistryOwner,
    ViewModelStoreOwner,
    OnBackPressedDispatcherOwner {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    private val dispatcher = OnBackPressedDispatcher()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val onBackPressedDispatcher: OnBackPressedDispatcher get() = dispatcher

    private var view: ComposeView? = null
    private var pill: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private var focusable = false
    private var imeHeight = 0
    private var insetLeft = 0
    private var insetRight = 0

    /** Physical screen size, which the interpreter measures regions against. */
    val screenSize: Pair<Int, Int>
        get() = windowManager.maximumWindowMetrics.bounds.let { it.width() to it.height() }

    init {
        savedState.performAttach()
        savedState.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    fun show() {
        removePill()
        if (view != null) return
        val compose = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides this@OverlayHost) {
                    CalmTheme { CalmScreen(session) }
                }
            }
        }
        attachOwners(compose)
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            BASE_FLAGS or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "Calm ports"
        }
        windowManager.addView(compose, p)
        view = compose
        params = p
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    /** Swap the full calm screen for a small "Calm" button over the real app (video, say). */
    fun showPill(label: String, onTap: () -> Unit) {
        removeFull()
        if (pill != null) return
        val compose = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { CalmTheme { CalmPill(label, onTap) } }
        }
        attachOwners(compose)
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = 24
            y = 160
            title = "Calm ports pill"
        }
        windowManager.addView(compose, p)
        pill = compose
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun removePill() {
        pill?.let { v ->
            v.disposeComposition()
            runCatching { windowManager.removeView(v) }
        }
        pill = null
    }

    /** Temporarily remove every overlay view so system dialogs, Recents, and screenshots are unobstructed. */
    fun hide() {
        removeFull()
        removePill()
    }

    /**
     * Focusable only while there are fields to type in; shortened above a visible soft keyboard.
     * [com.rohan.calmports.ui.CalmScreen] relies on this and does not apply `imePadding()`.
     */
    fun update(focusable: Boolean, imeHeight: Int) {
        val p = params ?: return
        val ime = if (focusable) imeHeight else 0
        if (focusable == this.focusable && ime == this.imeHeight) return
        this.focusable = focusable
        this.imeHeight = ime
        p.flags = BASE_FLAGS or if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        p.height = if (ime > 0) (screenSize.second - ime).coerceAtLeast(1) else WindowManager.LayoutParams.MATCH_PARENT
        view?.let { runCatching { windowManager.updateViewLayout(it, p) } }
    }

    /**
     * This window is above bubbles and the notification shade, so it has to move for them: hidden
     * while [hidden], otherwise narrowed to leave a collapsed bubble's strip uncovered.
     */
    fun makeRoom(hidden: Boolean, left: Int, right: Int) {
        val v = view ?: return
        val p = params ?: return
        v.visibility = if (hidden) View.GONE else View.VISIBLE
        if (left == insetLeft && right == insetRight) return
        insetLeft = left
        insetRight = right
        p.x = left
        p.width = if (left + right > 0) (screenSize.first - left - right).coerceAtLeast(1) else WindowManager.LayoutParams.MATCH_PARENT
        runCatching { windowManager.updateViewLayout(v, p) }
    }

    /** Back for the calm screen's own layers (the options list). True if one took it. */
    fun consumeBack(): Boolean {
        if (!dispatcher.hasEnabledCallbacks()) return false
        dispatcher.onBackPressed()
        return true
    }

    private fun removeFull() {
        view?.let { v ->
            v.disposeComposition()
            runCatching { windowManager.removeView(v) }
        }
        view = null
        params = null
        focusable = false
        imeHeight = 0
        insetLeft = 0
        insetRight = 0
    }

    fun destroy() {
        removeFull()
        removePill()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        store.clear()
    }

    private fun attachOwners(v: View) {
        v.setViewTreeLifecycleOwner(this)
        v.setViewTreeSavedStateRegistryOwner(this)
        v.setViewTreeViewModelStoreOwner(this)
        v.setViewTreeOnBackPressedDispatcherOwner(this)
    }

    private companion object {
        const val BASE_FLAGS = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
    }
}

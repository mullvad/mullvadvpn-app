package net.mullvad.mullvadvpn.app.debugmenu

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.StrictMode
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.mockk.every
import io.mockk.spyk
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.app.debugmenu.ToggleableOption.VoucherAlwaysSucceeds
import net.mullvad.mullvadvpn.feature.redeemvoucher.impl.VoucherDialogViewModel
import org.koin.core.context.loadKoinModules
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val debugVoucherModule = module {
    viewModel {
        val realVm =
            VoucherDialogViewModel(
                voucherRepository = get(),
                internetAvailableUseCase = get(),
            )
        spyk(realVm).also { spyVm ->
            every { spyVm.onRedeem(any()) } answers
                {
                    if (DebugRepository.isOn(VoucherAlwaysSucceeds)) {
                        DebugHooks.onRedeem(realVm, firstArg())
                    } else {
                        callOriginal()
                    }
                }
        }
    }
    viewModel { DebugDialogViewModel(dataStore = get()) }
}

class DebugHookProvider : ContentProvider() {

    @Suppress("InjectDispatcher")
    override fun onCreate(): Boolean {
        CoroutineScope(Dispatchers.Default).launch {
            DebugHooks.preload()
        }

        val app = context?.applicationContext as? Application ?: return true
        val installed = AtomicBoolean(false)

        app.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {

                private var activeDialog: AlertDialog? = null

                @Suppress("ReturnCount")
                @SuppressLint("ClickableViewAccessibility")
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                    val window: Window = activity.window ?: return
                    val originalCallback = window.callback ?: return
                    if (originalCallback is DebugWindowCallback) return

                    if (installed.compareAndSet(false, true)) {
                        val oldPolicy = StrictMode.allowThreadDiskWrites()
                        try {
                            loadKoinModules(debugVoucherModule)
                        } finally {
                            StrictMode.setThreadPolicy(oldPolicy)
                        }
                        app.unregisterActivityLifecycleCallbacks(this)
                    }

                    val gestureDetector =
                        GestureDetector(
                            activity,
                            object : GestureDetector.SimpleOnGestureListener() {
                                override fun onDown(e: MotionEvent): Boolean {
                                    // Must return true so DecorView keeps receiving ACTION_UP
                                    // and the second tap of the gesture.
                                    return true
                                }

                                override fun onDoubleTap(e: MotionEvent): Boolean {
                                    onNonClickableSurfaceDoubleTapped(activity)
                                    return true
                                }
                            },
                        )

                    window.callback =
                        DebugWindowCallback(
                            delegate = originalCallback,
                            window = window,
                            gestureDetector = gestureDetector,
                        )
                }

                private fun onNonClickableSurfaceDoubleTapped(activity: Activity) {
                    if (activity.isFinishing || activity.isDestroyed) return
                    if (activeDialog?.isShowing == true) return

                    val dialog = AlertDialog.Builder(activity).create()
                    dialog.setOwnerActivity(activity)

                    dialog.window?.decorView?.let { decorView ->
                        if (activity is LifecycleOwner) {
                            decorView.setViewTreeLifecycleOwner(activity)
                        }
                        if (activity is SavedStateRegistryOwner) {
                            decorView.setViewTreeSavedStateRegistryOwner(activity)
                        }
                        if (activity is ViewModelStoreOwner) {
                            decorView.setViewTreeViewModelStoreOwner(activity)
                        }
                    }

                    val composeView =
                        ComposeView(activity).apply {
                            setContent {
                                DebugDialog(onDismiss = { dialog.dismiss() })
                            }
                        }

                    dialog.setView(composeView)
                    dialog.setOnDismissListener {
                        if (activeDialog === dialog) {
                            activeDialog = null
                        }
                    }
                    dialog.window?.setBackgroundDrawable(
                        android.graphics.Color.TRANSPARENT.toDrawable(),
                    )

                    activeDialog = dialog
                    dialog.show()

                    val metrics = activity.resources.displayMetrics
                    val width = (metrics.widthPixels * 0.90).toInt() // 90% of screen width
                    val height = (metrics.heightPixels * 0.70).toInt() // 70% of screen height
                    dialog.window?.setLayout(width, height)
                }

                override fun onActivityDestroyed(activity: Activity) {
                    if (activeDialog?.ownerActivity === activity) {
                        activeDialog?.dismiss()
                        activeDialog = null
                    }
                }

                override fun onActivityStarted(a: Activity) = Unit

                override fun onActivityResumed(a: Activity) = Unit

                override fun onActivityPaused(a: Activity) = Unit

                override fun onActivityStopped(a: Activity) = Unit

                override fun onActivitySaveInstanceState(a: Activity, outState: Bundle) = Unit
            },
        )
        return true
    }

    override fun query(
        u: Uri,
        p: Array<out String>?,
        s: String?,
        a: Array<out String>?,
        o: String?,
    ): Cursor? = null

    override fun getType(u: Uri): String? = null

    override fun insert(u: Uri, v: ContentValues?): Uri? = null

    override fun delete(u: Uri, s: String?, a: Array<out String>?): Int = 0

    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?): Int = 0
}

private class DebugWindowCallback(
    private val delegate: Window.Callback,
    private val window: Window,
    private val gestureDetector: GestureDetector,
) : Window.Callback by delegate {

    private var trackingGesture = false

    override fun dispatchTouchEvent(event: MotionEvent?): Boolean {
        if (event != null) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val decorView = window.decorView
                    trackingGesture = !hasClickListenerAt(decorView, event.x, event.y)
                    if (trackingGesture) {
                        gestureDetector.onTouchEvent(event)
                    }
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    if (trackingGesture) {
                        gestureDetector.onTouchEvent(event)
                        trackingGesture = false
                    }
                }
                else -> {
                    if (trackingGesture) {
                        gestureDetector.onTouchEvent(event)
                    }
                }
            }
        }

        // Always let the app process the touch normally
        return delegate.dispatchTouchEvent(event)
    }
}

@Suppress("ReturnCount")
private fun hasClickListenerAt(view: View, windowX: Float, windowY: Float): Boolean {
    if (view.visibility != View.VISIBLE || !isPointInView(view, windowX, windowY)) {
        return false
    }

    // Check Compose semantics nodes if this view hosts Compose content
    if (view is RootForTest && hasComposeClickListenerAt(view, windowX, windowY)) {
        return true
    }

    // Check children in reverse draw order (top-most first)
    if (view is ViewGroup) {
        for (i in view.childCount - 1 downTo 0) {
            if (hasClickListenerAt(view.getChildAt(i), windowX, windowY)) {
                return true
            }
        }
    }

    // Standard Android View click check
    return view.hasOnClickListeners() || view.isClickable
}

private fun hasComposeClickListenerAt(
    root: RootForTest,
    windowX: Float,
    windowY: Float,
): Boolean {
    val point = Offset(windowX, windowY)
    val nodes = root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false)
    return nodes.any { node ->
        val config = node.config
        val isInteractive =
            SemanticsActions.OnClick in config ||
                SemanticsActions.OnLongClick in config ||
                SemanticsActions.SetText in config
        isInteractive && node.boundsInWindow.contains(point)
    }
}

private fun isPointInView(view: View, windowX: Float, windowY: Float): Boolean {
    val location = IntArray(2)
    view.getLocationInWindow(location)
    val left = location[0].toFloat()
    val top = location[1].toFloat()
    return windowX >= left &&
        windowX < left + view.width &&
        windowY >= top &&
        windowY < top + view.height
}

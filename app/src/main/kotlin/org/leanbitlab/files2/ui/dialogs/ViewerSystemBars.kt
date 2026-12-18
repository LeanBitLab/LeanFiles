package org.leanbitlab.files2.ui.dialogs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.leanbitlab.files2.ui.state.findActivity

/**
 * For viewers drawn on a black backdrop: status-bar icons stay light, and the bar can be hidden
 * (a swipe from the top edge shows it briefly). Both are undone when the viewer leaves.
 */
@Composable
internal fun ViewerSystemBars(hideStatusBar: Boolean) {
    val activity = findActivity(LocalContext.current) ?: return
    DisposableEffect(activity, hideStatusBar) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        val wasLight = controller.isAppearanceLightStatusBars
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.isAppearanceLightStatusBars = false
        if (hideStatusBar) controller.hide(WindowInsetsCompat.Type.statusBars())
        onDispose {
            controller.show(WindowInsetsCompat.Type.statusBars())
            controller.isAppearanceLightStatusBars = wasLight
        }
    }
}

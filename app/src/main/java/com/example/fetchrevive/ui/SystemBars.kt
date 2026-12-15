package com.example.fetchrevive.ui

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.itos.coui.theme.CouiTheme

/**
 * Android 17 / API 37 系统栏适配。
 *
 * 地图与玻璃浮层绘制到状态栏、导航栏和任务栏下方；这里只控制透明度和图标明暗，
 * 不再设置不透明系统栏底色，也不强制系统添加对比度遮罩。
 */
@Composable
fun SystemBars() {
    val view = LocalView.current
    if (view.isInEditMode) return

    val darkTheme = CouiTheme.isDark
    DisposableEffect(view, darkTheme) {
        val activity = view.context as? Activity
        if (activity != null) {
            val window = activity.window
            WindowCompat.setDecorFitsSystemWindows(window, false)

            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onDispose { }
    }
}

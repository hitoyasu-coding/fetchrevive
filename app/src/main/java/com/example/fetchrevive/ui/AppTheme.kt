package com.example.fetchrevive.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.itos.coui.theme.CouiTheme
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.theme.MochiMaterials

/**
 * ReFetch 主题根。
 *
 * COUI-Kit 提供 ColorOS 风格控件；Mochi Compose 提供 Apache-2.0 液态玻璃底栏。
 */
@Composable
fun FetchTheme(content: @Composable () -> Unit) {
    val controller = remember { ThemeController(ColorSchemeMode.MonetSystem) }
    MochiTheme(
        controller = controller,
        // 不使用 Mochi 的 AGSL 液态玻璃：它在部分平板/高刷屏设备上开销过高。
        // 页面玻璃由轻量快照模糊实现，这里只保留图标与主题。
        materials = MochiMaterials(),
        systemBarAppearance = false
    ) {
        CouiTheme {
            SystemBars()
            content()
        }
    }
}

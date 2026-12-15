package com.example.fetchrevive.util

import android.os.Build
import android.view.Window
import java.util.Locale

/**
 * Xiaomi / Samsung 私有背景模糊探测。
 *
 * 只在对应厂商设备上尝试已知的方法名；任何反射失败都静默回退到应用内实色玻璃，
 * 不影响地图与正常渲染。不同 ROM 的方法名可能变化，因此这里不会假设一定成功。
 */
object VendorBlur {
    private val manufacturer: String
        get() = Build.MANUFACTURER.lowercase(Locale.ROOT)

    private val isXiaomi: Boolean
        get() = manufacturer.contains("xiaomi") || manufacturer.contains("redmi") || manufacturer.contains("poco")

    private val isSamsung: Boolean
        get() = manufacturer.contains("samsung")

    fun apply(window: Window, radiusPx: Int): Boolean {
        if (!isXiaomi && !isSamsung) return false

        val candidates = listOf(
            "setBackgroundBlurRadius",
            "setBlurRadius",
            "setMiuiBlur",
            "setBackgroundBlur"
        )

        invokeInt(window, candidates, radiusPx) && return true
        invokeFloat(window, candidates, radiusPx.toFloat()) && return true

        val decor = runCatching { window.decorView }.getOrNull() ?: return false
        invokeInt(decor, candidates, radiusPx) && return true
        invokeFloat(decor, candidates, radiusPx.toFloat()) && return true
        return false
    }

    private fun invokeInt(target: Any, names: List<String>, value: Int): Boolean {
        names.forEach { name ->
            runCatching {
                target.javaClass.getMethod(name, Int::class.javaPrimitiveType).invoke(target, value)
            }.onSuccess { return true }
        }
        return false
    }

    private fun invokeFloat(target: Any, names: List<String>, value: Float): Boolean {
        names.forEach { name ->
            runCatching {
                target.javaClass.getMethod(name, Float::class.javaPrimitiveType).invoke(target, value)
            }.onSuccess { return true }
        }
        return false
    }
}

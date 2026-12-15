package com.example.fetchrevive.power

import android.app.ActivityManager
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PowerCadence(
    val rssiIntervalMs: Long,
    val batteryIntervalMs: Long,
    val scanMode: Int,
    val lowPower: Boolean
)

/**
 * 跨芯片的 Android 省电策略。
 *
 * 不依赖高通/天玑私有接口，而是使用系统公开的省电模式、热状态、屏幕状态和低内存设备
 * 标记进行降级；这些信号在 Snapdragon、Dimensity 平台上由系统统一提供。
 */
object PowerProfile {
    private val _lowPower = MutableStateFlow(false)
    val lowPower: StateFlow<Boolean> = _lowPower.asStateFlow()

    fun evaluate(context: Context, foreground: Boolean): PowerCadence {
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val activity = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val thermal = if (Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else 0
        val powerSave = power.isPowerSaveMode
        val screenOn = power.isInteractive
        val lowRam = activity.isLowRamDevice
        val thermallyLimited = thermal >= PowerManager.THERMAL_STATUS_SEVERE
        val lowPower = powerSave || thermallyLimited || lowRam || !screenOn

        _lowPower.value = lowPower

        return when {
            powerSave || thermallyLimited -> PowerCadence(
                rssiIntervalMs = 30_000,
                batteryIntervalMs = 120_000,
                scanMode = ScanSettings.SCAN_MODE_LOW_POWER,
                lowPower = true
            )

            lowRam -> PowerCadence(
                rssiIntervalMs = 20_000,
                batteryIntervalMs = 90_000,
                scanMode = ScanSettings.SCAN_MODE_LOW_POWER,
                lowPower = true
            )

            !foreground || !screenOn -> PowerCadence(
                rssiIntervalMs = 15_000,
                batteryIntervalMs = 60_000,
                scanMode = ScanSettings.SCAN_MODE_LOW_POWER,
                lowPower = true
            )

            thermal >= PowerManager.THERMAL_STATUS_MODERATE -> PowerCadence(
                rssiIntervalMs = 6_000,
                batteryIntervalMs = 30_000,
                scanMode = ScanSettings.SCAN_MODE_BALANCED,
                lowPower = false
            )

            else -> PowerCadence(
                rssiIntervalMs = 4_000,
                batteryIntervalMs = 20_000,
                scanMode = ScanSettings.SCAN_MODE_BALANCED,
                lowPower = false
            )
        }
    }

    fun refresh(context: Context, foreground: Boolean): PowerCadence = evaluate(context, foreground)
}

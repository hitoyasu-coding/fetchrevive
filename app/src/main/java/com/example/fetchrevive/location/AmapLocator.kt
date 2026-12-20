package com.example.fetchrevive.location

import android.content.Context
import com.amap.api.location.AMapLocationClient
import com.amap.api.location.AMapLocationClientOption
import com.example.fetchrevive.settings.AmapKeyManager
import com.example.fetchrevive.settings.AppSettingsStore
import com.example.fetchrevive.util.Permissions

object AmapLocator {
    // 演示版（com.example.fetchrevive.demo）固定的虚拟位置：广州大学城 · 中山大学东校园。
    // 用于 UI 展示，避免暴露真实坐标；所有定位请求在此统一返回虚拟值，连接 Tag 后亦然。
    private const val VIRTUAL_LAT = 23.0436
    private const val VIRTUAL_LNG = 113.3842
    private const val VIRTUAL_ADDR = "广东省广州市番禺区大学城外环东路132号（中山大学东校园）"

    /** 获取一次当前位置；错误信息用于区分权限、Key、签名和网络问题。 */
    fun getCurrentLocation(
        context: Context,
        callback: (LastLocationStore.LastLocation?) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        // 演示版：直接返回虚拟坐标，不申请真实定位、不需要定位权限与 Key。
        if (com.example.fetchrevive.BuildConfig.VIRTUAL_LOCATION) {
            callback(
                LastLocationStore.LastLocation(
                    latitude = VIRTUAL_LAT,
                    longitude = VIRTUAL_LNG,
                    address = VIRTUAL_ADDR,
                    timestamp = System.currentTimeMillis()
                )
            )
            return
        }
        if (!Permissions.hasLocation(context)) {
            callback(null)
            onError("未授予定位权限")
            return
        }

        val key = AppSettingsStore.amapKey.value
        if (key.isBlank()) {
            callback(null)
            onError("高德 Key 为空，请在设置中填写并保存")
            return
        }
        AmapKeyManager.apply(context, key)

        try {
            val client = AMapLocationClient(context.applicationContext)
            val option = AMapLocationClientOption().apply {
                // “最后已知位置”不需要持续高精度 GPS，优先降低射频与定位功耗。
                locationMode = AMapLocationClientOption.AMapLocationMode.Battery_Saving
                isOnceLocation = true
                isNeedAddress = true
                isLocationCacheEnable = false
                httpTimeOut = 12_000
            }
            client.setLocationOption(option)
            client.setLocationListener { loc ->
                val result = if (loc != null && loc.errorCode == 0) {
                    LastLocationStore.LastLocation(
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        address = loc.address,
                        timestamp = System.currentTimeMillis()
                    )
                } else {
                    val code = loc?.errorCode ?: -1
                    val detail = loc?.errorInfo?.takeIf { it.isNotBlank() } ?: "未返回错误详情"
                    onError("高德错误 $code：$detail；请核对包名、签名 SHA-1、Key 与网络")
                    null
                }
                callback(result)
                client.stopLocation()
                client.onDestroy()
            }
            client.startLocation()
        } catch (e: Exception) {
            callback(null)
            onError("定位初始化失败：${e.message ?: e.javaClass.simpleName}")
        }
    }
}

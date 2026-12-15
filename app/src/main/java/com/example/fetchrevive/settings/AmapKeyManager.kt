package com.example.fetchrevive.settings

import android.content.Context
import android.util.Log
import com.amap.api.location.AMapLocationClient
import com.amap.api.maps.MapsInitializer

/**
 * 高德 Key 运行时注入。
 *
 * 地图使用 MapsInitializer.setApiKey；定位使用 AMapLocationClient.setApiKey，
 * 后者必须在创建 AMapLocationClient 实例之前调用。
 */
object AmapKeyManager {
    private const val TAG = "AmapKeyManager"

    fun apply(context: Context, key: String) {
        if (key.isBlank()) return
        try {
            MapsInitializer.updatePrivacyShow(context, true, true)
            MapsInitializer.updatePrivacyAgree(context, true)
            AMapLocationClient.updatePrivacyShow(context, true, true)
            AMapLocationClient.updatePrivacyAgree(context, true)

            MapsInitializer.setApiKey(key)
            AMapLocationClient.setApiKey(key)
        } catch (e: Throwable) {
            Log.w(TAG, "应用高德 Key 失败", e)
        }
    }
}

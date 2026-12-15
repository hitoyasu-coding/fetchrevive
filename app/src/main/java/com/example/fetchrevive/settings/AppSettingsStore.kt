package com.example.fetchrevive.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AppSettingsStore {
    private const val PREF = "fetch_revive_settings"
    private const val KEY_AMAP = "amap_key"
    // 默认值来自构建配置（local.properties 的 AMAP_KEY），未配置时为空，需用户自行填写。
    private const val DEFAULT_AMAP_KEY = com.example.fetchrevive.BuildConfig.AMAP_KEY

    private val _amapKey = MutableStateFlow(DEFAULT_AMAP_KEY)
    val amapKey: StateFlow<String> = _amapKey.asStateFlow()

    fun init(context: Context) {
        _amapKey.value = context.applicationContext
            .getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_AMAP, DEFAULT_AMAP_KEY).orEmpty()
    }

    fun saveAmapKey(context: Context, key: String) {
        val value = key.trim()
        context.applicationContext
            .getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_AMAP, value)
            .apply()
        _amapKey.value = value
    }

    fun clearAmapKey(context: Context) {
        saveAmapKey(context, "")
    }
}

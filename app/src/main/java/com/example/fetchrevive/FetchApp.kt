package com.example.fetchrevive

import android.app.Application
import com.example.fetchrevive.ble.FetchBleManager
import com.example.fetchrevive.push.PushManager
import com.example.fetchrevive.settings.AmapKeyManager
import com.example.fetchrevive.settings.AppSettingsStore

class FetchApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppSettingsStore.init(this)
        AmapKeyManager.apply(this, AppSettingsStore.amapKey.value)
        FetchBleManager.init(this)
        PushManager.init(this)
    }
}

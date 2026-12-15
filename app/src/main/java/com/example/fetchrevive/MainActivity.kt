package com.example.fetchrevive

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import com.example.fetchrevive.ble.FetchBleManager
import com.example.fetchrevive.ble.FetchForegroundService
import com.example.fetchrevive.push.PushManager
import com.example.fetchrevive.ui.FetchTheme
import com.example.fetchrevive.ui.HomeScreen
import com.example.fetchrevive.util.Permissions
import com.example.fetchrevive.util.VendorBlur

class MainActivity : ComponentActivity() {

    private val requestPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* 权限结果由各功能入口再次校验，这里不强制跳转 */ }

    override fun onStart() {
        super.onStart()
        PushManager.onAppStart()
        FetchBleManager.onAppForeground()
    }

    override fun onStop() {
        FetchBleManager.onAppBackground()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        // 仅小米/三星尝试私有模糊接口；失败时静默回退到应用内玻璃/实色。
        VendorBlur.apply(window, (24 * resources.displayMetrics.density).toInt())

        FetchBleManager.init(this)
        requestPermissions.launch(Permissions.required(this))

        setContent {
            FetchTheme {
                HomeScreen(
                    onScan = {
                        FetchForegroundService.start(this)
                        if (FetchBleManager.state.value.scanning) {
                            FetchBleManager.stopScan()
                        } else {
                            FetchBleManager.startScan()
                        }
                    },
                    onDisconnectAll = { FetchBleManager.disconnectAll() }
                )
            }
        }
    }
}

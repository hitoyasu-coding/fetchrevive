package com.example.fetchrevive.ble

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.fetchrevive.devices.DeviceStore
import com.example.fetchrevive.devices.FetchDevice
import com.example.fetchrevive.location.AmapLocator
import com.example.fetchrevive.location.LastLocationStore
import com.example.fetchrevive.power.PowerProfile
import com.example.fetchrevive.push.PushManager
import com.example.fetchrevive.util.Permissions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

data class FetchRuntimeState(
    val scanning: Boolean = false,
    val log: List<String> = emptyList()
)

/**
 * HTC Fetch 多设备 BLE 管理器。
 * 每发现一个 Fetch 即按 MAC 地址加入清单并独立连接，状态按地址隔离。
 */
object FetchBleManager {
    private const val TAG = "FetchBle"

    val SERVICE_UUID: UUID = UUID.fromString("0daa5375-02d3-4b47-b6b7-53408ff159e5")
    val NOTIFY_UUID: UUID = UUID.fromString("1daa5375-02d3-4b47-b6b7-53408ff159e5")
    val IMMEDIATE_ALERT_SERVICE: UUID = sigUuid(0x1802)
    val ALERT_LEVEL_CHAR: UUID = sigUuid(0x2A06)
    val BATTERY_SERVICE: UUID = sigUuid(0x180F)
    val BATTERY_LEVEL_CHAR: UUID = sigUuid(0x2A19)
    val CCCD: UUID = sigUuid(0x2902)

    private val _state = MutableStateFlow(FetchRuntimeState())
    val state: StateFlow<FetchRuntimeState> = _state.asStateFlow()

    private var appContext: Context? = null
    private var bluetoothAdapter: BluetoothAdapter? = null

    private val gatts = mutableMapOf<String, BluetoothGatt>()
    private val alertChars = mutableMapOf<String, BluetoothGattCharacteristic?>()
    private val notifyChars = mutableMapOf<String, BluetoothGattCharacteristic?>()
    private val batteryChars = mutableMapOf<String, BluetoothGattCharacteristic?>()
    private val telemetryRunnables = mutableMapOf<String, Runnable>()
    private val operationInFlight = mutableMapOf<String, Boolean>()
    private val connecting = mutableSetOf<String>()
    private val awaySince = mutableMapOf<String, Long>()
    private val wasAway = mutableMapOf<String, Boolean>()
    // 部分三星设备对已配对设备默认用身份地址连接，Fetch 广播随机静态地址时会报 133/62。
    // 记录已尝试的地址类型，失败后用另一种类型重试。
    private val addressTypeAttempts = mutableMapOf<String, Int>()
    private val pendingConnections = mutableSetOf<String>()
    private val scanLogSeen = mutableSetOf<String>()
    private var scanExtensionCount = 0
    private val handler = Handler(Looper.getMainLooper())
    private var alertPlaying = false
    private var appForeground = false
    private var lastLocationRequestAt = 0L
    private var cachedLocation: LastLocationStore.LastLocation? = null
    private var cachedLocationAt = 0L
    private val scanTimeout: Runnable = Runnable {
        if (_state.value.scanning) {
            if (pendingConnections.isNotEmpty() && scanExtensionCount < 3) {
                scanExtensionCount++
                handler.postDelayed(scanTimeout, 10_000)
            } else {
                stopScan()
                appendLog(
                    if (pendingConnections.isNotEmpty()) "等待设备广播超时，扫描已停止"
                    else "扫描已自动结束，以降低射频功耗"
                )
            }
        }
    }

    private fun sigUuid(id: Int): UUID =
        UUID.fromString(String.format(Locale.US, "%08X-0000-1000-8000-00805F9B34FB", 0x0000 or id))

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        DeviceStore.init(appContext!!)
        val manager = appContext!!.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = manager.adapter
        PowerProfile.refresh(appContext!!, foreground = true)
    }

    fun onAppForeground() {
        appForeground = true
        val ctx = appContext ?: return
        PowerProfile.refresh(ctx, foreground = true)
        gatts.keys.toList().forEach { address ->
            gatts[address]?.let { startTelemetryPolling(address, it) }
        }
    }

    fun onAppBackground() {
        appForeground = false
        val ctx = appContext ?: return
        stopScan()
        PowerProfile.refresh(ctx, foreground = false)
        gatts.keys.toList().forEach { address ->
            gatts[address]?.let { startTelemetryPolling(address, it) }
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val ctx = appContext ?: return
        if (!Permissions.hasBle(ctx)) {
            appendLog("缺少蓝牙权限，无法扫描")
            return
        }
        if (_state.value.scanning) return
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            appendLog("蓝牙未开启")
            return
        }
        _state.value = _state.value.copy(scanning = true)
        scanLogSeen.clear()
        scanExtensionCount = 0
        val cadence = PowerProfile.evaluate(ctx, foreground = true)
        val settings = ScanSettings.Builder()
            .setScanMode(cadence.scanMode)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        adapter.bluetoothLeScanner?.startScan(null, settings, scanCallback)
        handler.removeCallbacks(scanTimeout)
        handler.postDelayed(scanTimeout, 20_000)
        appendLog("正在扫描 HTC Fetch（20 秒后自动结束）")
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        val ctx = appContext ?: return
        if (!Permissions.hasBle(ctx)) return
        bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        handler.removeCallbacks(scanTimeout)
        pendingConnections.clear()
        if (_state.value.scanning) appendLog("已停止扫描")
        _state.value = _state.value.copy(scanning = false)
    }

    @SuppressLint("MissingPermission")
    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val address = result.device.address
            if (pendingConnections.remove(address)) {
                appendLog("扫描发现待连接设备 $address，正在连接")
                connect(result.device)
                return
            }
            val recordName = result.scanRecord?.deviceName
            val name = result.device.name ?: recordName ?: ""
            val uuids = result.scanRecord?.serviceUuids?.map { it.uuid }.orEmpty()
            if (scanLogSeen.add(address)) {
                val bytes = result.scanRecord?.bytes
                    ?.joinToString("") { "%02X".format(it) }
                    ?: "<无>"
                val manufacturer = result.scanRecord?.manufacturerSpecificData
                    ?.takeIf { it.size() > 0 }
                    ?.let { data ->
                        (0 until data.size()).joinToString(",") { i ->
                            "${data.keyAt(i)}:${data.valueAt(i)?.joinToString("") { b -> "%02X".format(b) }}"
                        }
                    } ?: "<无>"
                appendLog(
                    "BLE 广播 $address name=${name.ifBlank { "<空>" }} rssi=${result.rssi} " +
                        "uuids=${uuids.joinToString(",") { it.toString().take(8) }.ifBlank { "<无>" }} " +
                        "mfg=$manufacturer bytes=$bytes"
                )
            }
            val advertised = uuids.any { it == SERVICE_UUID || it == IMMEDIATE_ALERT_SERVICE }
            val looksLikeFetch = name.contains("fetch", ignoreCase = true) ||
                name.contains("htc", ignoreCase = true) ||
                advertised
            if (!looksLikeFetch) return

            if (gatts.containsKey(address)) return

            val existing = DeviceStore.devices.value.firstOrNull { it.address == address }
            if (existing == null) {
                val defaultName = "Fetch ${DeviceStore.devices.value.size + 1}"
                DeviceStore.addOrGet(address, defaultName)
                appendLog("发现新设备，已命名为 $defaultName")
            } else {
                appendLog("发现已保存设备：${existing.name}")
            }
            connect(result.device)
        }

        override fun onScanFailed(errorCode: Int) {
            handler.removeCallbacks(scanTimeout)
            pendingConnections.clear()
            appendLog("扫描失败，错误码 $errorCode")
            _state.value = _state.value.copy(scanning = false)
        }
    }

    /** 通过隐藏重载指定地址类型；不同 ROM 的签名略有差异，逐一尝试。 */
    private fun connectGattWithType(
        device: BluetoothDevice,
        ctx: Context,
        addressType: Int
    ): BluetoothGatt? {
        val signatures = arrayOf(
            arrayOf(
                Context::class.java,
                Boolean::class.javaPrimitiveType,
                BluetoothGattCallback::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            ),
            arrayOf(
                Context::class.java,
                Boolean::class.javaPrimitiveType,
                BluetoothGattCallback::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Handler::class.java
            )
        )
        signatures.forEach { params ->
            try {
                val method = BluetoothDevice::class.java.getDeclaredMethod("connectGatt", *params)
                method.isAccessible = true
                val args = if (params.size == 5) {
                    arrayOf(ctx, false, gattCallback, BluetoothDevice.TRANSPORT_LE, addressType)
                } else {
                    arrayOf(ctx, false, gattCallback, BluetoothDevice.TRANSPORT_LE, addressType, handler)
                }
                return method.invoke(device, *args) as? BluetoothGatt
            } catch (_: Throwable) {
                // 尝试下一种签名
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun connect(device: BluetoothDevice) {
        val ctx = appContext ?: return
        if (!Permissions.hasBle(ctx)) return
        val address = device.address
        if (!connecting.add(address)) return
        val existing = gatts[address]
        val connected = DeviceStore.devices.value.firstOrNull { it.address == address }?.connected == true
        if (existing != null) {
            if (connected) return
            stopTelemetryPolling(address)
            existing.close()
            gatts.remove(address)
        }
        // 已配对 Fetch 在系统里是 PUBLIC/身份地址，必须优先用身份类型连接；
        // 未配对设备才先尝试随机静态地址，失败后再切身份地址。
        val bonded = device.bondState == BluetoothDevice.BOND_BONDED
        val preferredType = if (bonded) 0 else 1
        val attempts = addressTypeAttempts[address] ?: 0
        val addressType = if (attempts == 0) preferredType else 1 - preferredType
        addressTypeAttempts[address] = attempts + 1
        val g = connectGattWithType(device, ctx, addressType)
            ?: device.connectGatt(ctx, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        if (g == null) {
            connecting.remove(address)
            appendLog("${nameOf(address)} 无法创建 GATT 连接")
            return
        }
        gatts[address] = g
        DeviceStore.updateRuntime(address, connected = false, seen = true)
        val bondLabel = if (bonded) "已配对" else "未配对"
        val typeLabel = if (addressType == 1) "随机" else "身份"
        appendLog("正在连接 ${nameOf(address)}（$bondLabel，地址类型 $typeLabel）")
    }

    /** 手动连接已保存设备或用户输入的 MAC 地址。 */
    @SuppressLint("MissingPermission")
    fun connectSaved(address: String) {
        val ctx = appContext ?: return
        if (!Permissions.hasBle(ctx)) {
            appendLog("缺少蓝牙权限，无法连接")
            return
        }
        val normalized = address.trim().uppercase()
        if (!Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$").matches(normalized)) {
            appendLog("MAC 地址格式不正确")
            return
        }
        if (DeviceStore.devices.value.none { it.address == normalized }) {
            DeviceStore.addOrGet(normalized, "Fetch ${DeviceStore.devices.value.size + 1}")
        }
        val remote = bluetoothAdapter?.getRemoteDevice(normalized)
        if (remote == null) {
            appendLog("蓝牙不可用，无法连接")
            return
        }
        // 直连可能失败（设备尚未广播/已改随机地址），同时启动扫描兜底等待该 MAC 出现。
        pendingConnections.add(normalized)
        connect(remote)
        if (!_state.value.scanning) startScan()
        appendLog("已发起直连，同时扫描等待 ${nameOf(normalized)} 广播")
    }

    @SuppressLint("MissingPermission")
    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            val address = g.device.address
            if (!isCurrentGatt(address, g)) {
                g.close()
                return
            }
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    appendLog("${nameOf(address)} 已连接，发现服务")
                    addressTypeAttempts.remove(address)
                    connecting.remove(address)
                    pendingConnections.remove(address)
                    DeviceStore.updateRuntime(address, connected = true, seen = true)
                    g.discoverServices()
                    recordLastLocation(address)
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    appendLog("${nameOf(address)} 连接断开（status=$status）")
                    stopTelemetryPolling(address)
                    operationInFlight.remove(address)
                    DeviceStore.updateRuntime(address, connected = false, clearRssi = true)
                    g.close()
                    gatts.remove(address)
                    alertChars.remove(address)
                    notifyChars.remove(address)
                    batteryChars.remove(address)
                    connecting.remove(address)
                    if (status != 0) {
                        appendLog("连接未成功（status=$status），可在设备详情或设置中重试")
                        // 首选地址类型失败时，换另一种地址类型再试一次。
                        if ((addressTypeAttempts[address] ?: 0) < 2) {
                            appendLog("地址类型不匹配，换另一种地址类型重试")
                            handler.postDelayed({ connectSaved(address) }, 400)
                        }
                    }
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val address = g.device.address
            if (!isCurrentGatt(address, g)) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                appendLog("${nameOf(address)} 服务发现失败")
                return
            }
            alertChars[address] = g.getService(IMMEDIATE_ALERT_SERVICE)
                ?.getCharacteristic(ALERT_LEVEL_CHAR)
            batteryChars[address] = g.getService(BATTERY_SERVICE)
                ?.getCharacteristic(BATTERY_LEVEL_CHAR)
            notifyChars[address] = g.getService(SERVICE_UUID)
                ?.getCharacteristic(NOTIFY_UUID)

            if (alertChars[address] == null) appendLog("${nameOf(address)} 无 Immediate Alert 特征")
            if (notifyChars[address] == null) appendLog("${nameOf(address)} 无按键通知特征")
            if (batteryChars[address] == null) appendLog("${nameOf(address)} 无 Battery 特征")

            val enabled = DeviceStore.devices.value.firstOrNull { it.address == address }?.findPhoneEnabled ?: true
            if (enabled) setFindPhoneInternal(address, g, true)
            // 等 CCCD 写入完成后再读取首个电量，降低 GATT_BUSY 的概率。
            handler.postDelayed({
                if (readBatteryInternal(address, g)) operationInFlight[address] = true
            }, 900)
            startTelemetryPolling(address, g)
            appendLog("${nameOf(address)} 协议已就绪，遥测按当前电源状态自适应刷新")
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid == NOTIFY_UUID) onFetchButtonPressed(g.device.address)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == NOTIFY_UUID) onFetchButtonPressed(g.device.address)
        }

        override fun onCharacteristicRead(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            handleBatteryRead(g.device.address, characteristic, value, status)
        }

        override fun onCharacteristicRead(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            @Suppress("DEPRECATION")
            handleBatteryRead(
                g.device.address,
                characteristic,
                characteristic.value ?: byteArrayOf(),
                status
            )
        }

        @Suppress("DEPRECATION")
        override fun onDescriptorWrite(
            g: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            operationInFlight[g.device.address] = false
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            operationInFlight[g.device.address] = false
        }

        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
            val address = g.device.address
            operationInFlight[address] = false
            if (status != BluetoothGatt.GATT_SUCCESS) return
            DeviceStore.updateRuntime(address, rssi = rssi, seen = true)
            val device = DeviceStore.devices.value.firstOrNull { it.address == address } ?: return
            if (!device.awayAlertEnabled) {
                awaySince[address] = 0L
                wasAway[address] = false
                return
            }
            if (rssi <= device.awayThreshold) {
                wasAway[address] = true
                if ((awaySince[address] ?: 0L) == 0L) awaySince[address] = System.currentTimeMillis()
                if (System.currentTimeMillis() - awaySince[address]!! > 8_000) {
                    sendAlertNotification(
                        "${device.name} 正在远离",
                        "RSSI $rssi dBm，请检查物品是否落下"
                    )
                    awaySince[address] = 0L
                }
            } else {
                val hadBeenAway = wasAway[address] == true
                wasAway[address] = false
                awaySince[address] = 0L
                // 6 dB 滞回，避免在阈值附近反复触发“回到范围”
                if (hadBeenAway && rssi >= device.awayThreshold + 6) {
                    appendLog("${device.name} 已回到范围，发送推送")
                    PushManager.sendReturnToRange(device.name)
                }
            }
        }
    }

    private fun handleBatteryRead(
        address: String,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
        status: Int
    ) {
        operationInFlight[address] = false
        if (status != BluetoothGatt.GATT_SUCCESS) return
        if (characteristic.uuid == BATTERY_LEVEL_CHAR && value.isNotEmpty()) {
            val level = value[0].toInt() and 0xFF
            DeviceStore.updateRuntime(address, battery = level.coerceIn(0, 100), seen = true)
            appendLog("${nameOf(address)} 电量 $level%")
        }
    }

    @SuppressLint("MissingPermission")
    private fun readBatteryInternal(address: String, g: BluetoothGatt): Boolean {
        val ch = batteryChars[address] ?: return false
        return g.readCharacteristic(ch)
    }

    @SuppressLint("MissingPermission")
    fun refreshBattery(address: String) {
        val g = gatts[address]
        if (g == null || operationInFlight[address] == true || !readBatteryInternal(address, g)) {
            appendLog("${nameOf(address)} 暂时无法读取电量，将在下一轮自动重试")
        } else {
            operationInFlight[address] = true
        }
    }

    @SuppressLint("MissingPermission")
    private fun setFindPhoneInternal(address: String, g: BluetoothGatt, enabled: Boolean) {
        val ch = notifyChars[address] ?: return
        g.setCharacteristicNotification(ch, enabled)
        val descriptor = ch.getDescriptor(CCCD) ?: return
        val value = if (enabled)
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        else
            BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
        operationInFlight[address] = true
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(descriptor, value)
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = value
            @Suppress("DEPRECATION")
            g.writeDescriptor(descriptor)
        }
        handler.postDelayed({ operationInFlight[address] = false }, 3_000)
        appendLog("${nameOf(address)} ${if (enabled) "已开启" else "已关闭"}找手机通知")
    }

    fun setFindPhone(address: String, enabled: Boolean) {
        DeviceStore.setFindPhone(address, enabled)
        gatts[address]?.let { setFindPhoneInternal(address, it, enabled) }
    }

    fun setAwayAlert(address: String, enabled: Boolean) {
        DeviceStore.setAwayAlert(address, enabled)
    }

    fun setAwayThreshold(address: String, threshold: Int) {
        DeviceStore.setAwayThreshold(address, threshold)
    }

    /** 让指定 Fetch 蜂鸣。level=1 轻度，2 高强度。 */
    @SuppressLint("MissingPermission")
    fun ring(address: String, level: Int = 2) {
        val ctx = appContext ?: return
        if (!Permissions.hasBle(ctx)) {
            appendLog("缺少蓝牙权限，无法响铃")
            return
        }
        val g = gatts[address]
        val ch = alertChars[address]
        if (g == null || ch == null) {
            appendLog("${nameOf(address)} 尚未连接或协议未就绪")
            return
        }
        val value = byteArrayOf(level.toByte().coerceIn(0, 2))
        val writeType = if (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        operationInFlight[address] = true
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(ch, value, writeType)
        } else {
            @Suppress("DEPRECATION")
            ch.writeType = writeType
            @Suppress("DEPRECATION")
            ch.value = value
            @Suppress("DEPRECATION")
            g.writeCharacteristic(ch)
        }
        handler.postDelayed({ operationInFlight[address] = false }, 3_000)
        appendLog("已让 ${nameOf(address)} 响铃")
    }

    private fun onFetchButtonPressed(address: String) {
        appendLog("${nameOf(address)} 按钮触发：手机响铃/振动")
        val ctx = appContext ?: return
        val vibrator = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 350, 200, 350), -1))
        if (!alertPlaying) {
            alertPlaying = true
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val ringtone = RingtoneManager.getRingtone(ctx, uri)
                ringtone?.play()
                handler.postDelayed({
                    ringtone?.stop()
                    alertPlaying = false
                }, 5_000)
            } catch (e: Exception) {
                Log.w(TAG, "播放铃声失败", e)
                alertPlaying = false
            }
        }
        sendAlertNotification("${nameOf(address)} 呼叫手机", "你按下了设备上的按钮")
    }

    @SuppressLint("MissingPermission")
    private fun startTelemetryPolling(address: String, g: BluetoothGatt) {
        stopTelemetryPolling(address)
        val ctx = appContext ?: return
        var cadence = PowerProfile.evaluate(ctx, foreground = appForeground)
        var nextRssiAt = SystemClock.elapsedRealtime() + cadence.rssiIntervalMs
        var nextBatteryAt = SystemClock.elapsedRealtime() + cadence.batteryIntervalMs
        val runnable = object : Runnable {
            override fun run() {
                val device = DeviceStore.devices.value.firstOrNull { it.address == address }
                if (device?.connected != true) return

                cadence = PowerProfile.evaluate(ctx, foreground = appForeground)
                val now = SystemClock.elapsedRealtime()
                if (operationInFlight[address] == true) {
                    handler.postDelayed(this, 1_000)
                    return
                }

                var nextAt = minOf(nextRssiAt, nextBatteryAt)
                if (now >= nextBatteryAt) {
                    if (readBatteryInternal(address, g)) {
                        operationInFlight[address] = true
                        nextBatteryAt = now + cadence.batteryIntervalMs
                    } else {
                        nextBatteryAt = now + 2_000
                    }
                    nextAt = minOf(nextRssiAt, nextBatteryAt)
                } else if (now >= nextRssiAt) {
                    if (g.readRemoteRssi()) {
                        operationInFlight[address] = true
                        nextRssiAt = now + cadence.rssiIntervalMs
                    } else {
                        nextRssiAt = now + 2_000
                    }
                    nextAt = minOf(nextRssiAt, nextBatteryAt)
                }

                handler.postDelayed(this, (nextAt - now).coerceAtLeast(1_000))
            }
        }
        telemetryRunnables[address] = runnable
        handler.postDelayed(runnable, minOf(cadence.rssiIntervalMs, cadence.batteryIntervalMs))
    }

    private fun stopTelemetryPolling(address: String) {
        telemetryRunnables.remove(address)?.let { handler.removeCallbacks(it) }
        awaySince[address] = 0L
        wasAway[address] = false
    }

    private fun recordLastLocation(address: String) {
        val ctx = appContext ?: return
        val now = SystemClock.elapsedRealtime()
        val cached = cachedLocation
        if (cached != null && now - cachedLocationAt < 60_000) {
            DeviceStore.saveLocation(address, cached)
            appendLog("${nameOf(address)} 已复用最近定位，减少 GPS 唤醒")
            return
        }
        if (now - lastLocationRequestAt < 15_000) {
            appendLog("${nameOf(address)} 定位请求已合并，稍后自动记录")
            return
        }
        lastLocationRequestAt = now
        AmapLocator.getCurrentLocation(
            context = ctx,
            callback = { loc ->
                if (loc != null) {
                    cachedLocation = loc
                    cachedLocationAt = SystemClock.elapsedRealtime()
                    DeviceStore.saveLocation(address, loc)
                    DeviceStore.devices.value
                        .filter { it.lastLocation == null }
                        .forEach { DeviceStore.saveLocation(it.address, loc) }
                    appendLog("${nameOf(address)} 已记录最后位置")
                }
            },
            onError = { error -> appendLog("${nameOf(address)} 定位失败：$error") }
        )
    }

    fun refreshLocation(address: String) {
        recordLastLocation(address)
    }

    @SuppressLint("MissingPermission")
    fun disconnect(address: String) {
        stopTelemetryPolling(address)
        operationInFlight.remove(address)
        pendingConnections.remove(address)
        gatts.remove(address)?.close()
        alertChars.remove(address)
        notifyChars.remove(address)
        batteryChars.remove(address)
        DeviceStore.updateRuntime(address, connected = false, clearRssi = true)
        appendLog("${nameOf(address)} 已断开")
    }

    fun disconnectAll() {
        gatts.keys.toList().forEach { disconnect(it) }
    }

    fun removeDevice(address: String) {
        disconnect(address)
        DeviceStore.remove(address)
        appendLog("设备已从清单移除")
    }

    fun sendAlertNotification(title: String, text: String) {
        val ctx = appContext ?: return
        if (!Permissions.hasNotifications(ctx)) return
        val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "fetch_alert"
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Fetch 提醒", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val notification = NotificationCompat.Builder(ctx, channelId)
            .setSmallIcon(com.example.fetchrevive.R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        manager.notify(2001, notification)
    }

    private fun isCurrentGatt(address: String, g: BluetoothGatt): Boolean = gatts[address] === g

    private fun nameOf(address: String): String =
        DeviceStore.devices.value.firstOrNull { it.address == address }?.name ?: address

    fun device(address: String): FetchDevice? =
        DeviceStore.devices.value.firstOrNull { it.address == address }

    private fun appendLog(message: String) {
        val now = java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(java.util.Date())
        val updated = (_state.value.log + "$now  $message").takeLast(30)
        _state.value = _state.value.copy(log = updated)
        Log.d(TAG, message)
    }
}

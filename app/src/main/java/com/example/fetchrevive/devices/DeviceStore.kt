package com.example.fetchrevive.devices

import android.content.Context
import com.example.fetchrevive.location.LastLocationStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class FetchDevice(
    val address: String,
    val name: String,
    val addedAt: Long = System.currentTimeMillis(),
    val lastSeen: Long = 0L,
    val connected: Boolean = false,
    val rssi: Int? = null,
    val battery: Int? = null,
    val findPhoneEnabled: Boolean = true,
    val awayAlertEnabled: Boolean = true,
    val awayThreshold: Int = -75,
    val category: String = "fetch",
    val lastLocation: LastLocationStore.LastLocation? = null
)

data class ItemPreset(val id: String, val label: String, val iconName: String)

/** 自定义物品类型把图标名编码进 category：custom:<iconName>，名称存在 device.name。 */
private const val CUSTOM_CATEGORY_PREFIX = "custom:"

fun iconNameForCategory(category: String): String =
    if (category.startsWith(CUSTOM_CATEGORY_PREFIX)) {
        category.removePrefix(CUSTOM_CATEGORY_PREFIX).ifEmpty { "radio" }
    } else {
        itemPresets.firstOrNull { it.id == category }?.iconName ?: "radio"
    }

fun customCategory(iconName: String): String = CUSTOM_CATEGORY_PREFIX + iconName

/** 常用防丢场景；图标来自 Mochi 内置的开源 Ionicons 矢量库（MIT）。 */
val itemPresets = listOf(
    ItemPreset("child", "小孩", "person"),
    ItemPreset("keys", "钥匙", "key"),
    ItemPreset("cat", "猫咪", "paw"),
    ItemPreset("dog", "狗狗", "paw"),
    ItemPreset("backpack", "背包", "bag"),
    ItemPreset("wallet", "钱包", "wallet"),
    ItemPreset("luggage", "行李箱", "briefcase"),
    ItemPreset("bike", "自行车", "bicycle"),
    ItemPreset("car", "汽车", "car"),
    ItemPreset("umbrella", "雨伞", "umbrella")
)

object DeviceStore {
    private const val PREF = "fetch_revive_devices"
    private const val KEY_LIST = "list"

    private val _devices = MutableStateFlow<List<FetchDevice>>(emptyList())
    val devices: StateFlow<List<FetchDevice>> = _devices.asStateFlow()

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val json = prefs!!.getString(KEY_LIST, "[]") ?: "[]"
        val list = mutableListOf<FetchDevice>()
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                val locJson = o.optJSONObject("location")
                val loc = if (locJson != null) {
                    LastLocationStore.LastLocation(
                        latitude = locJson.getDouble("lat"),
                        longitude = locJson.getDouble("lng"),
                        address = locJson.optString("addr").takeIf { it.isNotEmpty() },
                        timestamp = locJson.optLong("time")
                    )
                } else null
                list.add(
                    FetchDevice(
                        address = o.getString("address"),
                        name = o.optString("name", "Fetch"),
                        addedAt = o.optLong("added", System.currentTimeMillis()),
                        lastSeen = o.optLong("seen", 0L),
                        findPhoneEnabled = o.optBoolean("findPhone", true),
                        awayAlertEnabled = o.optBoolean("awayAlert", true),
                        awayThreshold = o.optInt("threshold", -75),
                        category = o.optString("category", "fetch"),
                        lastLocation = loc
                    )
                )
            }
        } catch (_: Exception) {
        }
        _devices.value = list
    }

    private fun persist() {
        val array = JSONArray()
        _devices.value.forEach { d ->
            val o = JSONObject()
            o.put("address", d.address)
            o.put("name", d.name)
            o.put("added", d.addedAt)
            o.put("seen", d.lastSeen)
            o.put("findPhone", d.findPhoneEnabled)
            o.put("awayAlert", d.awayAlertEnabled)
            o.put("threshold", d.awayThreshold)
            o.put("category", d.category)
            d.lastLocation?.let { loc ->
                val locJson = JSONObject()
                locJson.put("lat", loc.latitude)
                locJson.put("lng", loc.longitude)
                locJson.put("addr", loc.address ?: "")
                locJson.put("time", loc.timestamp)
                o.put("location", locJson)
            }
            array.put(o)
        }
        prefs?.edit()?.putString(KEY_LIST, array.toString())?.apply()
    }

    fun addOrGet(address: String, defaultName: String): FetchDevice {
        val existing = _devices.value.firstOrNull { it.address == address }
        if (existing != null) return existing
        val device = FetchDevice(
            address = address,
            name = defaultName,
            addedAt = System.currentTimeMillis()
        )
        _devices.value = _devices.value + device
        persist()
        return device
    }

    private fun update(address: String, transform: (FetchDevice) -> FetchDevice, save: Boolean = false) {
        val updated = _devices.value.map { if (it.address == address) transform(it) else it }
        _devices.value = updated
        if (save) persist()
    }

    fun rename(address: String, name: String) {
        val trimmed = name.trim().takeIf { it.isNotEmpty() } ?: return
        update(address, { it.copy(name = trimmed) }, save = true)
    }

    fun applyPreset(address: String, preset: ItemPreset) {
        update(address, { it.copy(name = preset.label, category = preset.id) }, save = true)
    }

    fun applyCustomPreset(address: String, label: String, iconName: String) {
        val trimmed = label.trim().takeIf { it.isNotEmpty() } ?: return
        update(
            address,
            { it.copy(name = trimmed, category = customCategory(iconName)) },
            save = true
        )
    }

    fun setFindPhone(address: String, enabled: Boolean) {
        update(address, { it.copy(findPhoneEnabled = enabled) }, save = true)
    }

    fun setAwayAlert(address: String, enabled: Boolean) {
        update(address, { it.copy(awayAlertEnabled = enabled) }, save = true)
    }

    fun setAwayThreshold(address: String, threshold: Int) {
        update(address, { it.copy(awayThreshold = threshold) }, save = true)
    }

    fun saveLocation(address: String, location: LastLocationStore.LastLocation) {
        update(address, {
            it.copy(
                lastLocation = location,
                lastSeen = System.currentTimeMillis()
            )
        }, save = true)
    }

    fun updateRuntime(
        address: String,
        connected: Boolean? = null,
        rssi: Int? = null,
        battery: Int? = null,
        seen: Boolean = false,
        clearRssi: Boolean = false
    ) {
        update(address, {
            it.copy(
                connected = connected ?: it.connected,
                rssi = if (clearRssi) null else (rssi ?: it.rssi),
                battery = battery ?: it.battery,
                lastSeen = if (seen) System.currentTimeMillis() else it.lastSeen
            )
        })
    }

    fun remove(address: String) {
        _devices.value = _devices.value.filterNot { it.address == address }
        persist()
    }
}

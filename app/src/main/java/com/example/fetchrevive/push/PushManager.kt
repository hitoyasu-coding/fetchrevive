package com.example.fetchrevive.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.fetchrevive.BuildConfig
import com.umeng.commonsdk.UMConfigure
import com.umeng.message.PushAgent
import com.umeng.message.api.UPushRegisterCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.android.agoo.oppo.OppoRegister
import org.android.agoo.xiaomi.MiPushRegistar
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 推送门面。
 *
 * 实际厂商推送（小米 / OPPO）需要：
 * 1) 在 gradle.properties 填写友盟、小米、OPPO 凭证；
 * 2) 配置 PUSH_BACKEND_URL，由服务端调用友盟/厂商推送 API。
 * 未配置服务端时使用本地通知回退，保证“回到范围”事件不会丢失。
 */
object PushManager {
    private const val TAG = "PushManager"

    private val _deviceToken = MutableStateFlow<String?>(null)
    val deviceToken: StateFlow<String?> = _deviceToken.asStateFlow()

    private val _provider = MutableStateFlow("未初始化")
    val provider: StateFlow<String> = _provider.asStateFlow()

    private var appContext: Context? = null
    private var initialized = false

    val vendorProvider: String
        get() {
            val manufacturer = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
            return when {
                manufacturer.contains("xiaomi") || manufacturer.contains("redmi") -> "xiaomi"
                manufacturer.contains("oppo") || manufacturer.contains("oneplus") || manufacturer.contains("realme") -> "oppo"
                else -> "umeng"
            }
        }

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        appContext = context.applicationContext
        _provider.value = vendorProvider

        UMConfigure.setLogEnabled(false)
        UMConfigure.preInit(appContext!!, BuildConfig.UMENG_APPKEY, BuildConfig.UMENG_CHANNEL)

        if (BuildConfig.UMENG_APPKEY.isBlank() || BuildConfig.UMENG_MESSAGE_SECRET.isBlank()) {
            Log.w(TAG, "友盟凭证未配置，推送使用本地通知回退")
            return
        }

        UMConfigure.init(
            appContext!!,
            BuildConfig.UMENG_APPKEY,
            BuildConfig.UMENG_CHANNEL.ifBlank { "FetchRevive" },
            UMConfigure.DEVICE_TYPE_PHONE,
            BuildConfig.UMENG_MESSAGE_SECRET
        )

        val agent = PushAgent.getInstance(appContext!!)
        agent.notificationOnForeground = true
        agent.register(object : UPushRegisterCallback {
            override fun onSuccess(deviceToken: String?) {
                _deviceToken.value = deviceToken
                Log.i(TAG, "推送注册成功，deviceToken=$deviceToken")
            }

            override fun onFailure(errCode: String?, errDesc: String?) {
                Log.w(TAG, "推送注册失败：$errCode $errDesc")
            }
        })

        if (BuildConfig.XIAOMI_APP_ID.isNotBlank() && BuildConfig.XIAOMI_APP_KEY.isNotBlank()) {
            MiPushRegistar.register(
                appContext!!,
                BuildConfig.XIAOMI_APP_ID,
                BuildConfig.XIAOMI_APP_KEY,
                false
            )
        }
        if (BuildConfig.OPPO_APP_KEY.isNotBlank() && BuildConfig.OPPO_APP_SECRET.isNotBlank()) {
            OppoRegister.register(
                appContext!!,
                BuildConfig.OPPO_APP_KEY,
                BuildConfig.OPPO_APP_SECRET
            )
        }
    }

    fun onAppStart() {
        appContext?.let { PushAgent.getInstance(it).onAppStart() }
    }

    /** “回到范围”事件：优先走服务端推送通道，失败或没配置服务端则本地通知。 */
    fun sendReturnToRange(deviceName: String) {
        val title = "$deviceName 回到范围"
        val text = "$deviceName 已重新进入蓝牙范围"
        val token = _deviceToken.value
        val endpoint = BuildConfig.PUSH_BACKEND_URL

        if (token.isNullOrBlank() || endpoint.isBlank()) {
            localNotification(title, text)
            return
        }

        Thread {
            try {
                val payload = JSONObject()
                    .put("event", "return_to_range")
                    .put("deviceName", deviceName)
                    .put("deviceToken", token)
                    .put("provider", vendorProvider)
                    .put("title", title)
                    .put("body", text)
                    .toString()

                val connection = URL(endpoint).openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.doOutput = true
                connection.connectTimeout = 8_000
                connection.readTimeout = 8_000
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                if (code !in 200..299) {
                    Log.w(TAG, "推送服务返回 $code，改用本地通知")
                    appContext?.let { localNotification(title, text) }
                }
                connection.disconnect()
            } catch (e: Exception) {
                Log.w(TAG, "推送发送失败，改用本地通知", e)
                appContext?.let { localNotification(title, text) }
            }
        }.start()
    }

    fun localNotification(title: String, text: String) {
        val ctx = appContext ?: return
        val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "fetch_push"
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Fetch 推送", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val notification = NotificationCompat.Builder(ctx, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        manager.notify(3001, notification)
    }
}

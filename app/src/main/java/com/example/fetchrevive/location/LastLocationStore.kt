package com.example.fetchrevive.location

import android.content.Context

object LastLocationStore {
    data class LastLocation(
        val latitude: Double,
        val longitude: Double,
        val address: String?,
        val timestamp: Long
    )

    private const val PREF = "fetch_revive_prefs"
    private const val KEY_LAT = "last_lat"
    private const val KEY_LNG = "last_lng"
    private const val KEY_ADDR = "last_addr"
    private const val KEY_TIME = "last_time"

    fun save(context: Context, location: LastLocation) {
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_LAT, location.latitude.toFloat())
            .putFloat(KEY_LNG, location.longitude.toFloat())
            .putString(KEY_ADDR, location.address ?: "")
            .putLong(KEY_TIME, location.timestamp)
            .apply()
    }
}

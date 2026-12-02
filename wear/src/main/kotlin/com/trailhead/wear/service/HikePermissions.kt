package com.trailhead.wear.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.content.ContextCompat

/** Runtime permissions for a hike, including the Wear OS 6 (API 36) heart-rate change. */
object HikePermissions {
    private const val READ_HEART_RATE = "android.permission.health.READ_HEART_RATE"

    /** BODY_SENSORS up to API 35; READ_HEART_RATE from API 36 (Wear OS 6, Galaxy Watch 8). */
    fun heartRatePermission(): String =
        if (Build.VERSION.SDK_INT >= 36) READ_HEART_RATE else Manifest.permission.BODY_SENSORS

    fun requestList(): Array<String> = buildList {
        add(Manifest.permission.ACTIVITY_RECOGNITION)
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(heartRatePermission())
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasHeartRate(context: Context) = granted(context, heartRatePermission())
    fun hasActivityRecognition(context: Context) = granted(context, Manifest.permission.ACTIVITY_RECOGNITION)
    fun hasLocation(context: Context) = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    /**
     * Foreground-service types may only be claimed for permissions that are already granted,
     * otherwise startForeground throws. Returns 0 if neither type can be used.
     */
    fun foregroundServiceType(context: Context): Int {
        var type = 0
        if (hasLocation(context)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        if (Build.VERSION.SDK_INT >= 34 && (hasActivityRecognition(context) || hasHeartRate(context))) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        }
        return type
    }
}

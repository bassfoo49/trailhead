package com.trailhead.app.ui.map

import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.trailhead.app.maps.NetworkStatus

/** Whether the phone is online, kept up to date as the connection comes and goes. */
@Composable
fun rememberIsOnline(): Boolean {
    val context = LocalContext.current
    var online by remember { mutableStateOf(NetworkStatus.isOnline(context)) }
    DisposableEffect(context) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = NetworkStatus.isOnline(context) }
            override fun onLost(network: Network) { online = NetworkStatus.isOnline(context) }
            override fun onCapabilitiesChanged(network: Network, caps: android.net.NetworkCapabilities) {
                online = NetworkStatus.isOnline(context)
            }
        }
        manager?.registerDefaultNetworkCallback(callback)
        onDispose { manager?.unregisterNetworkCallback(callback) }
    }
    return online
}

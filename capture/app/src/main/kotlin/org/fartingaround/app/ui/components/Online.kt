package org.fartingaround.app.ui.components

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** Whether the phone has signal right now. Only words on the screen depend on it: sending waits for a connection by itself. */
@Composable
fun rememberOnline(): Boolean {
	val context = LocalContext.current
	val cm = remember { context.getSystemService(ConnectivityManager::class.java) }
	fun now() = cm?.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
	var online by remember { mutableStateOf(now()) }
	DisposableEffect(cm) {
		val watch = object : ConnectivityManager.NetworkCallback() {
			override fun onAvailable(network: Network) { online = true }
			override fun onLost(network: Network) { online = now() }
		}
		runCatching { cm?.registerDefaultNetworkCallback(watch) }
		onDispose { runCatching { cm?.unregisterNetworkCallback(watch) } }
	}
	return online
}

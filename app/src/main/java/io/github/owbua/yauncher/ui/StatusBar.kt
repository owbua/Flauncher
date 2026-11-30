// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.owbua.yauncher.LauncherState
import io.github.owbua.yauncher.R
import kotlinx.coroutines.launch

/** What the network icons show. */
data class NetState(
    val wifi: Boolean = false,
    /** 0..3 */
    val wifiLevel: Int = 0,
    val ethernet: Boolean = false,
    val vpn: Boolean = false,
) {
    val online get() = wifi || ethernet
}

private fun readNetState(cm: ConnectivityManager): NetState {
    var s = NetState()
    @Suppress("DEPRECATION")
    for (n in cm.allNetworks) {
        val caps = cm.getNetworkCapabilities(n) ?: continue
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) s = s.copy(vpn = true)
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) s = s.copy(ethernet = true)
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            val rssi = if (Build.VERSION.SDK_INT >= 29) caps.signalStrength else Int.MIN_VALUE
            val level = when {
                rssi == Int.MIN_VALUE -> 3 // unknown: show full bars
                rssi >= -60 -> 3
                rssi >= -70 -> 2
                rssi >= -80 -> 1
                else -> 0
            }
            s = s.copy(wifi = true, wifiLevel = maxOf(s.wifiLevel, level))
        }
    }
    return s
}

/** Live network state; listens to every network (VPN, Wi-Fi, Ethernet). */
@Composable
fun rememberNetState(): NetState {
    val context = LocalContext.current
    val state by produceState(initialValue = NetState()) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@produceState
        value = runCatching { readNetState(cm) }.getOrDefault(NetState())
        val cb = object : ConnectivityManager.NetworkCallback() {
            fun refresh() { launch { value = runCatching { readNetState(cm) }.getOrDefault(value) } }
            override fun onAvailable(network: Network) = refresh()
            override fun onLost(network: Network) = refresh()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh()
        }
        val request = NetworkRequest.Builder()
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) // include VPNs
            .build()
        val ok = runCatching { cm.registerNetworkCallback(request, cb) }.isSuccess
        awaitDispose { if (ok) runCatching { cm.unregisterNetworkCallback(cb) } }
    }
    return state
}

/**
 * Clock + quick icons at the top right: VPN (opens Tailscale), network
 * (opens Wi-Fi settings) and the Fire TV settings gear. Reached with ▲ from
 * the first row of apps.
 */
@Composable
fun StatusBar(state: LauncherState, canFocus: Boolean, showClock: Boolean, modifier: Modifier = Modifier) {
    val net = rememberNetState()
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (showClock) {
            Clock()
            Spacer(Modifier.width(18.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusIcon(canFocus, onClick = state::openVpnApp) { tint ->
                drawVpn(tint, active = net.vpn)
            }
            StatusIcon(canFocus, onClick = state::openWifiSettings) { tint ->
                if (net.ethernet && !net.wifi) drawEthernet(tint) else drawWifi(tint, if (net.wifi) net.wifiLevel else -1)
            }
            StatusIcon(canFocus, onClick = state::openSystemSettings, gear = true) { }
        }
    }
}

@Composable
private fun StatusIcon(
    canFocus: Boolean,
    onClick: () -> Unit,
    gear: Boolean = false,
    draw: DrawScope.(Color) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(if (focused) Y.focus else Color.Transparent, tween(140), label = "bg")
    val tint = if (focused) Y.onFocus else Y.text.copy(alpha = 0.9f)
    val scale by animateFloatAsState(if (focused) 1.15f else 1f, spring(0.7f, 500f), label = "s")
    Box(
        Modifier
            .size(40.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(bg)
            .focusProperties { this.canFocus = canFocus }
            .onFocusChanged { focused = it.isFocused }
            .okClick(onClick)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        if (gear) {
            Icon(painterResource(R.drawable.ic_gear), contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        } else {
            Canvas(Modifier.size(24.dp)) { draw(tint) }
        }
    }
}

// --- hand-drawn icons (24x24 grid) -------------------------------------------

/** Wi-Fi fan; [level] -1 = offline (all dim with a slash), 0..3 = bright arcs. */
private fun DrawScope.drawWifi(color: Color, level: Int) {
    val u = size.width / 24f
    val center = Offset(12f * u, 19.5f * u)
    val dim = color.copy(alpha = 0.3f)
    drawCircle(if (level >= 0) color else dim, radius = 1.8f * u, center = center)
    for (i in 1..3) {
        val r = (4.2f * i) * u
        drawArc(
            color = if (level >= i) color else dim,
            startAngle = 225f, sweepAngle = 90f, useCenter = false,
            topLeft = Offset(center.x - r, center.y - r), size = Size(2 * r, 2 * r),
            style = Stroke(width = 2.2f * u, cap = StrokeCap.Round),
        )
    }
    if (level < 0) {
        drawLine(color, Offset(4f * u, 4f * u), Offset(20f * u, 20f * u), strokeWidth = 2.2f * u, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawEthernet(color: Color) {
    val u = size.width / 24f
    val stroke = Stroke(width = 2f * u)
    drawRoundRect(color, Offset(4f * u, 6f * u), Size(16f * u, 12f * u), CornerRadius(2f * u), style = stroke)
    drawRect(color, Offset(9f * u, 15f * u), Size(6f * u, 3f * u))
    for (i in 0..3) drawRect(color, Offset((7.5f + i * 2.5f) * u, 8.5f * u), Size(1.4f * u, 3f * u))
}

/** Padlock: closed and bright while a VPN is up, open and dim otherwise. */
private fun DrawScope.drawVpn(color: Color, active: Boolean) {
    val u = size.width / 24f
    val c = if (active) color else color.copy(alpha = 0.45f)
    val r = 5f * u
    val shackleLeft = 7f * u
    val lift = if (active) 0f else 2.5f * u
    drawArc(
        c, startAngle = 180f, sweepAngle = 180f, useCenter = false,
        topLeft = Offset(shackleLeft, 3.5f * u - lift), size = Size(2 * r, 2 * r),
        style = Stroke(width = 2.2f * u, cap = StrokeCap.Round),
    )
    drawLine(c, Offset(shackleLeft, 8.5f * u - lift), Offset(shackleLeft, 11f * u), strokeWidth = 2.2f * u)
    drawLine(c, Offset(shackleLeft + 2 * r, 8.5f * u - lift), Offset(shackleLeft + 2 * r, 11f * u), strokeWidth = 2.2f * u)
    drawRoundRect(c, Offset(4.5f * u, 10.5f * u), Size(15f * u, 10.5f * u), CornerRadius(2.2f * u))
    if (active) drawCircle(Y.positive, radius = 2.6f * u, center = Offset(19.5f * u, 19.5f * u))
}

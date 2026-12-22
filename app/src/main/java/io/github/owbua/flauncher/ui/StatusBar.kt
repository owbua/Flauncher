// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.ui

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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.owbua.flauncher.LauncherState
import io.github.owbua.flauncher.R
import io.github.owbua.flauncher.home.ObtainiumUpdates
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
            // Only shown while Obtainium reports updates.
            val context = LocalContext.current
            LaunchedEffect(Unit) { ObtainiumUpdates.load(context) }
            val updates = ObtainiumUpdates.count
            if (updates > 0) {
                StatusIcon(canFocus, onClick = state::openObtainium) { tint -> drawUpdates(tint, updates) }
            }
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
    val bg by animateColorAsState(if (focused) Tones.focus else Color.Transparent, tween(140), label = "bg")
    val tint = if (focused) Tones.onFocus else Tones.text.copy(alpha = 0.9f)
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
internal fun DrawScope.drawWifi(color: Color, level: Int) {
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

/**
 * Padlock with a status badge. Connected: closed lock, green badge with a tick.
 * Not connected: open lock (shackle swung up), red badge with a cross – readable
 * from the sofa without having to compare brightness.
 */
internal fun DrawScope.drawVpn(color: Color, active: Boolean) {
    val u = size.width / 24f
    val r = 4.6f * u
    val left = 6.4f * u
    val stroke = 2.2f * u
    // open lock: shackle lifted and only anchored on the left
    val lift = if (active) 0f else 3.2f * u
    val top = 3.2f * u - lift
    drawArc(
        color, startAngle = 180f, sweepAngle = 180f, useCenter = false,
        topLeft = Offset(left, top), size = Size(2 * r, 2 * r),
        style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    drawLine(color, Offset(left, top + r), Offset(left, 11f * u), strokeWidth = stroke)
    drawLine(color, Offset(left + 2 * r, top + r), Offset(left + 2 * r, if (active) 11f * u else top + r + 1.2f * u),
        strokeWidth = stroke, cap = StrokeCap.Round)
    drawRoundRect(color, Offset(3.6f * u, 10.5f * u), Size(13.6f * u, 10.2f * u), CornerRadius(2.2f * u))

    // status badge bottom-right
    val c = Offset(18.6f * u, 17.6f * u)
    val br = 5.2f * u
    drawCircle(if (active) Tones.positive else Color(0xFFFF453A), radius = br, center = c)
    val w = 1.7f * u
    if (active) {
        drawLine(Color.White, Offset(c.x - 2.4f * u, c.y + 0.1f * u), Offset(c.x - 0.6f * u, c.y + 1.9f * u), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(c.x - 0.6f * u, c.y + 1.9f * u), Offset(c.x + 2.6f * u, c.y - 1.8f * u), strokeWidth = w, cap = StrokeCap.Round)
    } else {
        val d = 2.0f * u
        drawLine(Color.White, Offset(c.x - d, c.y - d), Offset(c.x + d, c.y + d), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(c.x + d, c.y - d), Offset(c.x - d, c.y + d), strokeWidth = w, cap = StrokeCap.Round)
    }
}

/** Download arrow into a tray, with a blue badge carrying the number of updates. */
internal fun DrawScope.drawUpdates(color: Color, count: Int) {
    val u = size.width / 24f
    val w = 2.2f * u
    // arrow
    drawLine(color, Offset(10f * u, 2.5f * u), Offset(10f * u, 13f * u), strokeWidth = w, cap = StrokeCap.Round)
    drawLine(color, Offset(5.8f * u, 9f * u), Offset(10f * u, 13.2f * u), strokeWidth = w, cap = StrokeCap.Round)
    drawLine(color, Offset(14.2f * u, 9f * u), Offset(10f * u, 13.2f * u), strokeWidth = w, cap = StrokeCap.Round)
    // tray
    drawLine(color, Offset(2.5f * u, 14.5f * u), Offset(2.5f * u, 19.5f * u), strokeWidth = w, cap = StrokeCap.Round)
    drawLine(color, Offset(2.5f * u, 19.5f * u), Offset(17.5f * u, 19.5f * u), strokeWidth = w, cap = StrokeCap.Round)
    drawLine(color, Offset(17.5f * u, 19.5f * u), Offset(17.5f * u, 17f * u), strokeWidth = w, cap = StrokeCap.Round)
    // badge
    val c = Offset(18.8f * u, 6.2f * u)
    val r = 5.4f * u
    drawCircle(Tones.accent, radius = r, center = c)
    val label = if (count > 9) "9+" else count.toString()
    drawIntoCanvas { canvas ->
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.color = android.graphics.Color.WHITE
            textSize = (if (label.length > 1) 6.2f else 7.6f) * u
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            textAlign = android.graphics.Paint.Align.CENTER
        }
        val y = c.y - (p.descent() + p.ascent()) / 2f
        canvas.nativeCanvas.drawText(label, c.x, y, p)
    }
}

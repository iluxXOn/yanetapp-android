package ru.yainternet.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.yainternet.R
import ru.yainternet.data.AppState
import ru.yainternet.ui.theme.Card
import ru.yainternet.ui.theme.CardBorder
import ru.yainternet.ui.theme.Lime
import ru.yainternet.ui.theme.LimeBright
import ru.yainternet.ui.theme.LimeDeep
import ru.yainternet.ui.theme.OnLime
import ru.yainternet.ui.theme.TextMain
import ru.yainternet.ui.theme.TextMuted
import ru.yainternet.ui.theme.pingColor
import ru.yainternet.vpn.VpnState

@Composable
fun HomeScreen(
    state: AppState,
    status: VpnState.Status,
    extras: UiExtras,
    onToggle: () -> Unit,
    onCheck: () -> Unit,
    onOpenServers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = state.currentServer()
    val connected = status is VpnState.Status.Connected
    val connecting = status is VpnState.Status.Connecting
    val uriHandler = LocalUriHandler.current

    // Scrolls on short screens instead of squeezing the button area; on tall ones the space is spread out.
    BoxWithConstraints(modifier.fillMaxSize()) {
        val minHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minHeight)
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                BrandLogo(Modifier.weight(1f))
                val support = current?.first?.info?.supportUrl
                if (support != null) {
                    RoundIconButton(R.drawable.ic_ya_support, stringResource(R.string.support)) {
                        runCatching { uriHandler.openUri(support) }
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PowerButton(connected = connected, connecting = connecting, onClick = onToggle)
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(
                        when {
                            connected -> R.string.status_connected
                            connecting -> R.string.status_connecting
                            else -> R.string.status_disconnected
                        }
                    ),
                    color = if (connected) Lime else TextMain,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                if (status is VpnState.Status.Connected) {
                    ConnectedTimer(status.since)
                } else if (!connecting) {
                    Text(stringResource(R.string.hint_tap_to_connect), color = TextMuted, fontSize = 15.sp)
                }
                if (connected) {
                    val check = extras.check
                    when {
                        extras.checking -> Text(stringResource(R.string.checking), color = TextMuted, fontSize = 14.sp)
                        check != null -> Text(
                            listOfNotNull(
                                stringResource(R.string.ping_ms, check.delayMs),
                                check.country,
                                check.ip?.let { "IP $it" },
                            ).joinToString(" · "),
                            color = TextMuted,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                        extras.checkFailed -> Text(stringResource(R.string.check_failed), color = TextMuted, fontSize = 14.sp)
                    }
                    PillButton(
                        text = stringResource(R.string.check_connection),
                        icon = R.drawable.ic_ya_activity,
                        enabled = !extras.checking,
                        onClick = onCheck,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (connected) SpeedRow(extras.downBps, extras.upBps)
                ServerCard(
                    name = current?.second?.name,
                    group = current?.first?.title,
                    delayMs = current?.second?.delayMs,
                    auto = current?.second?.isBalancer == true,
                    onOpenServers = onOpenServers,
                )
            }
        }
    }
}

@Composable
private fun ConnectedTimer(since: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val total = ((now - since) / 1000).coerceAtLeast(0)
    Text(
        "%02d:%02d:%02d".format(total / 3600, total / 60 % 60, total % 60),
        color = TextMuted,
        fontSize = 15.sp,
    )
}

@Composable
private fun PowerButton(connected: Boolean, connecting: Boolean, onClick: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "power")
    val pulse by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "pulse",
    )
    val iconColor by animateColorAsState(if (connected) OnLime else Lime, label = "icon")
    val label = stringResource(if (connected || connecting) R.string.power_disconnect else R.string.power_connect)

    Box(
        Modifier
            .size(200.dp)
            .border(1.dp, Lime.copy(alpha = 0.10f), CircleShape)
            .background(Lime.copy(alpha = 0.03f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (connected) {
            Box(
                Modifier
                    .size(170.dp)
                    .scale(1f + 0.3f * pulse)
                    .alpha(0.6f * (1f - pulse))
                    .border(2.dp, Lime, CircleShape)
            )
        }
        if (connecting) {
            CircularProgressIndicator(
                modifier = Modifier.size(178.dp),
                color = Lime,
                trackColor = Lime.copy(alpha = 0.12f),
                strokeWidth = 3.dp,
            )
        }
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = Color.Transparent,
            border = BorderStroke(2.dp, if (connected) Color(0xFFD4FF7A) else Lime.copy(alpha = 0.4f)),
            modifier = Modifier
                .size(154.dp)
                .shadow(
                    if (connected) 28.dp else 10.dp, CircleShape,
                    ambientColor = if (connected) Lime else Color.Black,
                    spotColor = if (connected) Lime else Color.Black,
                )
                .semantics { contentDescription = label },
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(
                        if (connected) Brush.verticalGradient(listOf(LimeBright, LimeDeep))
                        else Brush.verticalGradient(listOf(Color(0xFF131E14), Color(0xFF0F1810)))
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(painterResource(R.drawable.ic_ya_power), null, tint = iconColor, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(8.dp))
                Text(label.uppercase(), color = iconColor, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            }
        }
    }
}

@Composable
private fun SpeedRow(down: Long, up: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SpeedTile(R.drawable.ic_ya_arrow_down, stringResource(R.string.speed_down), down, Modifier.weight(1f))
        SpeedTile(R.drawable.ic_ya_arrow_up, stringResource(R.string.speed_up), up, Modifier.weight(1f))
    }
}

@Composable
private fun SpeedTile(icon: Int, label: String, bytesPerSec: Long, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Card,
        border = BorderStroke(1.dp, CardBorder),
        modifier = modifier,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(painterResource(icon), null, tint = Lime, modifier = Modifier.size(16.dp))
                Text(label, color = TextMuted, fontSize = 13.sp)
            }
            Text(formatSpeed(bytesPerSec), color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun formatSpeed(bytesPerSec: Long): String {
    val mbit = bytesPerSec * 8 / 1_000_000.0
    return if (mbit >= 0.1) stringResource(R.string.speed_mbit, mbit)
    else stringResource(R.string.speed_kbit, bytesPerSec * 8 / 1000)
}

@Composable
private fun ServerCard(name: String?, group: String?, delayMs: Int?, auto: Boolean, onOpenServers: () -> Unit) {
    Surface(
        onClick = onOpenServers,
        shape = RoundedCornerShape(24.dp),
        color = Card,
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .background(Lime.copy(alpha = 0.10f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (auto) R.drawable.ic_ya_bolt else R.drawable.ic_ya_globe_pin),
                    null, tint = Lime, modifier = Modifier.size(24.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(R.string.current_server), color = TextMuted, fontSize = 12.sp)
                Text(
                    name ?: stringResource(R.string.no_server),
                    color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 21.sp,
                )
                val details = listOfNotNull(
                    group,
                    if (auto) stringResource(R.string.auto_server) else null,
                ).joinToString(" · ")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (delayMs != null && delayMs >= 0) {
                        Box(Modifier.size(7.dp).background(pingColor(delayMs), CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ping_ms, delayMs), color = TextMuted, fontSize = 13.sp)
                        if (details.isNotEmpty()) Text(" · ", color = TextMuted, fontSize = 13.sp)
                    }
                    if (details.isNotEmpty()) {
                        Text(details, color = TextMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (name == null) {
                PillButton(stringResource(R.string.add_subscription_short), onClick = onOpenServers)
            } else {
                Icon(painterResource(R.drawable.ic_ya_chevron_right), stringResource(R.string.change), tint = TextMuted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

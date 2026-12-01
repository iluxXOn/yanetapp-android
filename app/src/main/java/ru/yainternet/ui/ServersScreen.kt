package ru.yainternet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.yainternet.R
import ru.yainternet.data.AppState
import ru.yainternet.data.Server
import ru.yainternet.data.Subscription
import ru.yainternet.ui.theme.Lime
import ru.yainternet.ui.theme.OnLime
import ru.yainternet.ui.theme.Orange
import ru.yainternet.ui.theme.TextMain
import ru.yainternet.ui.theme.TextMuted
import ru.yainternet.ui.theme.pingColor
import java.text.DateFormat
import java.util.Date

@Composable
fun ServersScreen(
    state: AppState,
    extras: UiExtras,
    onAdd: () -> Unit,
    onPing: () -> Unit,
    onSelect: (String) -> Unit,
    onAutoSelect: (Boolean) -> Unit,
    onToggleGroup: (String) -> Unit,
    onRefresh: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuFor by remember { mutableStateOf<Subscription?>(null) }
    var renameFor by remember { mutableStateOf<Subscription?>(null) }
    var removeFor by remember { mutableStateOf<Subscription?>(null) }
    val selectedId = state.currentServer()?.second?.id

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ScreenTitle(stringResource(R.string.tab_servers)) {
                if (state.subscriptions.isNotEmpty()) {
                    PillButton(
                        text = stringResource(if (extras.pinging) R.string.pinging else R.string.ping),
                        icon = R.drawable.ic_ya_activity,
                        enabled = !extras.pinging,
                        onClick = onPing,
                    )
                }
                RoundIconButton(R.drawable.ic_ya_plus, stringResource(R.string.add_subscription), filled = true, onClick = onAdd)
            }
        }

        if (state.subscriptions.isEmpty()) {
            item { EmptyServers(onAdd) }
        } else {
            item {
                BrandCard {
                    SwitchRow(
                        title = stringResource(R.string.auto_select),
                        subtitle = stringResource(R.string.auto_select_hint),
                        checked = state.settings.autoSelect,
                        onChange = onAutoSelect,
                    )
                }
            }
            items(state.subscriptions, key = { it.id }) { sub ->
                SubscriptionGroup(
                    sub = sub,
                    selectedId = selectedId,
                    onToggle = { onToggleGroup(sub.id) },
                    onMenu = { menuFor = sub },
                    onSelect = onSelect,
                )
            }
        }
    }

    menuFor?.let { sub ->
        GroupMenuDialog(
            sub = sub,
            refreshing = extras.refreshing,
            onDismiss = { menuFor = null },
            onRefresh = { onRefresh(sub.id); menuFor = null },
            onRename = { renameFor = sub; menuFor = null },
            onRemove = { removeFor = sub; menuFor = null },
        )
    }
    renameFor?.let { sub ->
        var text by remember(sub.id) { mutableStateOf(sub.title) }
        AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { onRename(sub.id, text); renameFor = null }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { renameFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    removeFor?.let { sub ->
        AlertDialog(
            onDismissRequest = { removeFor = null },
            title = { Text(stringResource(R.string.remove_subscription_q)) },
            text = { Text(sub.title) },
            confirmButton = {
                TextButton(onClick = { onRemove(sub.id); removeFor = null }) {
                    Text(stringResource(R.string.remove), color = Orange)
                }
            },
            dismissButton = { TextButton(onClick = { removeFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun EmptyServers(onAdd: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, Lime.copy(alpha = 0.3f), RoundedCornerShape(24.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.no_subscriptions), color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.no_subscriptions_hint), color = TextMuted, fontSize = 14.sp)
        PillButton(stringResource(R.string.add_subscription), icon = R.drawable.ic_ya_plus, filled = true, onClick = onAdd)
    }
}

@Composable
private fun SubscriptionGroup(
    sub: Subscription,
    selectedId: String?,
    onToggle: () -> Unit,
    onMenu: () -> Unit,
    onSelect: (String) -> Unit,
) {
    BrandCard {
        Row(Modifier.padding(start = 0.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(onClick = onToggle, color = Color.Transparent, modifier = Modifier.weight(1f)) {
                Row(
                    Modifier.heightIn(min = 52.dp).padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(sub.title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(groupMeta(sub), color = TextMuted, fontSize = 12.5.sp)
                    }
                    Icon(
                        painterResource(R.drawable.ic_ya_chevron_down), null, tint = TextMuted,
                        modifier = Modifier.size(20.dp).rotate(if (sub.collapsed) 0f else 180f),
                    )
                }
            }
            RoundIconButton(R.drawable.ic_ya_more, stringResource(R.string.subscription_actions, sub.title), onClick = onMenu)
        }
        if (!sub.collapsed) {
            sub.servers.forEach { server ->
                CardDivider()
                ServerRow(server, server.id == selectedId) { onSelect(server.id) }
            }
        }
    }
}

@Composable
private fun groupMeta(sub: Subscription): String {
    val count = androidx.compose.ui.res.pluralStringResource(R.plurals.servers_count, sub.servers.size, sub.servers.size)
    val expire = sub.info.expire?.let {
        stringResource(R.string.until_date, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it * 1000)))
    }
    return listOfNotNull(count, expire).joinToString(" · ")
}

@Composable
private fun ServerRow(server: Server, selected: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, color = if (selected) Lime.copy(alpha = 0.08f) else Color.Transparent) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(server.name, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (server.isBalancer) stringResource(R.string.protocol_balancer) else server.protocol.uppercase(),
                    color = if (server.isBalancer) Lime else TextMuted, fontSize = 12.5.sp,
                )
            }
            server.delayMs?.let { delay ->
                Text(
                    if (delay >= 0) stringResource(R.string.ping_ms, delay) else stringResource(R.string.ping_failed),
                    color = pingColor(delay), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                )
            }
            Box(
                Modifier
                    .size(22.dp)
                    .border(2.dp, if (selected) Lime else Color.White.copy(alpha = 0.28f), CircleShape)
                    .background(if (selected) Lime else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(painterResource(R.drawable.ic_ya_check), null, tint = OnLime, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun GroupMenuDialog(
    sub: Subscription,
    refreshing: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(sub.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                sub.info.announce?.let { Text(it, color = TextMuted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp)) }
                MenuAction(R.drawable.ic_ya_refresh, stringResource(R.string.refresh_servers), enabled = !refreshing, onClick = onRefresh)
                MenuAction(R.drawable.ic_ya_edit, stringResource(R.string.rename), onClick = onRename)
                MenuAction(R.drawable.ic_ya_trash, stringResource(R.string.remove_subscription), color = Orange, onClick = onRemove)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun MenuAction(icon: Int, text: String, color: Color = TextMain, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = 0.04f)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!enabled) CircularProgressIndicator(Modifier.size(20.dp), color = Lime, strokeWidth = 2.dp)
            else Icon(painterResource(icon), null, tint = if (color == TextMain) Lime else color, modifier = Modifier.size(20.dp))
            Text(text, color = color, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

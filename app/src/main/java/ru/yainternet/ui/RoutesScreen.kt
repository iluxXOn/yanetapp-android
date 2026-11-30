package ru.yainternet.ui

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.yainternet.R
import ru.yainternet.data.AppSettings
import ru.yainternet.data.PerAppMode
import ru.yainternet.ui.theme.CardBorder
import ru.yainternet.ui.theme.Lime
import ru.yainternet.ui.theme.OnLime
import ru.yainternet.ui.theme.TextMain
import ru.yainternet.ui.theme.TextMuted

private data class AppEntry(val pkg: String, val label: String)

@Composable
fun RoutesScreen(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val apps by produceState(emptyList<AppEntry>()) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
                .map { it.activityInfo.packageName }
                .distinct()
                .filter { it != context.packageName }
                .map { pkg ->
                    val label = try {
                        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                    } catch (_: Exception) {
                        pkg
                    }
                    AppEntry(pkg, label)
                }
                .sortedBy { it.label.lowercase() }
        }
    }
    val selected = settings.perAppPackages
    val visible = apps
        .filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }
        .sortedByDescending { it.pkg in selected }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { ScreenTitle(stringResource(R.string.tab_routes)) }
        item {
            BrandCard {
                SwitchRow(
                    title = stringResource(R.string.ru_direct),
                    subtitle = stringResource(R.string.ru_direct_hint),
                    checked = settings.ruDirect,
                    onChange = { on -> onChange { it.copy(ruDirect = on) } },
                )
            }
        }
        item { SectionLabel(stringResource(R.string.split_tunneling)) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val modes = listOf(PerAppMode.ALL to R.string.mode_all, PerAppMode.ONLY to R.string.mode_only, PerAppMode.EXCEPT to R.string.mode_except)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = settings.perAppMode == mode,
                            onClick = { onChange { it.copy(perAppMode = mode) } },
                            shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = Lime,
                                activeContentColor = OnLime,
                                inactiveContainerColor = Color.White.copy(alpha = 0.04f),
                                inactiveContentColor = TextMain,
                                activeBorderColor = Lime,
                                inactiveBorderColor = CardBorder,
                            ),
                            icon = {},
                        ) { Text(stringResource(label), fontWeight = FontWeight.Bold) }
                    }
                }
                Text(
                    stringResource(
                        when (settings.perAppMode) {
                            PerAppMode.ALL -> R.string.mode_all_hint
                            PerAppMode.ONLY -> R.string.mode_only_hint
                            PerAppMode.EXCEPT -> R.string.mode_except_hint
                        }
                    ),
                    color = TextMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        if (settings.perAppMode != PerAppMode.ALL) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search_apps)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lime, unfocusedBorderColor = CardBorder, cursorColor = Lime),
                )
            }
            items(visible, key = { it.pkg }) { app ->
                val checked = app.pkg in selected
                Surface(
                    onClick = {
                        onChange { s -> s.copy(perAppPackages = if (checked) s.perAppPackages - app.pkg else s.perAppPackages + app.pkg) }
                    },
                    shape = RoundedCornerShape(18.dp),
                    color = if (checked) Lime.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.03f),
                ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(app.label, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(app.pkg, color = TextMuted, fontSize = 12.sp)
                        }
                        Checkbox(
                            checked = checked,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(checkedColor = Lime, checkmarkColor = OnLime, uncheckedColor = TextMuted),
                        )
                    }
                }
            }
        }
    }
}

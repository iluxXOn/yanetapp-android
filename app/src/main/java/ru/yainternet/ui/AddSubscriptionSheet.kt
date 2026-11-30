package ru.yainternet.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.yainternet.R
import ru.yainternet.ui.theme.CardBorder
import ru.yainternet.ui.theme.Lime
import ru.yainternet.ui.theme.OnLime
import ru.yainternet.ui.theme.TextMain
import ru.yainternet.ui.theme.TextMuted

/** "Add subscription": paste from the clipboard or type the link. Works with any VPN service's link. */
@OptIn(ExperimentalMaterial3Api::class) // ModalBottomSheet: remove the opt-in once it is stable in Material 3.
@Composable
fun AddSubscriptionSheet(adding: Boolean, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var link by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF101B11),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.add_subscription), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(stringResource(R.string.add_subscription_hint), color = TextMuted, fontSize = 14.sp)

            Surface(
                onClick = {
                    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                    if (!clip.isNullOrBlank()) {
                        link = clip.trim()
                        onAdd(link)
                    }
                },
                enabled = !adding,
                shape = RoundedCornerShape(22.dp),
                color = Color.White.copy(alpha = 0.035f),
                border = BorderStroke(1.dp, CardBorder),
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    IconTile(R.drawable.ic_ya_clipboard)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.paste_from_clipboard), color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.paste_from_clipboard_hint), color = TextMuted, fontSize = 13.sp)
                    }
                }
            }

            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                label = { Text(stringResource(R.string.subscription_link)) },
                placeholder = { Text("https://…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Lime,
                    unfocusedBorderColor = CardBorder,
                    cursorColor = Lime,
                    focusedLabelColor = Lime,
                ),
            )

            Surface(
                onClick = { onAdd(link) },
                enabled = !adding && link.isNotBlank(),
                shape = RoundedCornerShape(28.dp),
                color = if (link.isNotBlank()) Lime else Lime.copy(alpha = 0.3f),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (adding) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = OnLime, strokeWidth = 2.dp)
                    } else {
                        Icon(painterResource(R.drawable.ic_ya_plus), null, tint = OnLime, modifier = Modifier.size(20.dp))
                        Text(
                            stringResource(R.string.add),
                            color = OnLime, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

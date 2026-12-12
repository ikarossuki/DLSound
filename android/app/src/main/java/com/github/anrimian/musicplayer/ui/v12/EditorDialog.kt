package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Keep actions reachable when a landscape IME leaves only one line of usable height. */
@Composable internal fun EditorDialog(
    title: String,
    dismiss: () -> Unit,
    enabled: Boolean,
    confirm: () -> Unit,
    action: String = "保存",
    fields: @Composable ColumnScope.() -> Unit
) {
    val shortWindow = windowSizeDp().height < 520.dp
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false
    )) {
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
                .semantics { paneTitle = title },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { dismiss() } })
            val wide = maxWidth >= 480.dp && shortWindow
            val compact = maxHeight < 185.dp
            val actions: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = dismiss) { Label("取消", 15, color = muted) }
                    TextButton(enabled = enabled, onClick = confirm) { Text(action) }
                }
            }
            Surface(
                modifier = Modifier.widthIn(max = if (wide) 670.dp else 410.dp)
                    .fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compact) 0.dp else 10.dp),
                shape = RoundedCornerShape(if (compact) 16.dp else 26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = if (compact) 2.dp else 16.dp)) {
                    if (!compact) Label(title, 19, bold = true, lines = 2, modifier = Modifier.padding(bottom = 12.dp))
                    if (wide) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp), content = fields)
                            Spacer(Modifier.width(12.dp))
                            actions()
                        }
                    } else {
                        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp), content = fields)
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                            actions()
                        }
                    }
                }
            }
        }
    }
}

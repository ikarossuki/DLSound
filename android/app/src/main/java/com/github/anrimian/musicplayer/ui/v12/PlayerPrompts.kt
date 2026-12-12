package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

/** Dialogs use the player's current palette even when it differs from the system theme. */
internal class PlayerPrompts {
    private var current by mutableStateOf<(@Composable () -> Unit)?>(null)

    private fun dismiss() { current = null }

    @Composable fun Show() {
        current?.let { dialog -> key(dialog) { dialog() } }
    }

    fun message(title: String, text: String, action: String = "完成") {
        confirm(title, text, action, cancellable = false) { }
    }

    fun confirm(
        title: String,
        text: String,
        action: String,
        destructive: Boolean = false,
        cancellable: Boolean = true,
        checkbox: String? = null,
        accept: (Boolean) -> Unit
    ) {
        current = {
            var checked by rememberSaveable { mutableStateOf(false) }
            AlertDialog(
                modifier = Modifier.padding(horizontal = 14.dp),
                onDismissRequest = ::dismiss,
                title = { Label(title, 20, bold = true) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Label(text, 15, color = muted)
                        if (checkbox != null) {
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { checked = it }
                                .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked, onCheckedChange = null)
                                Spacer(Modifier.width(12.dp))
                                Label(checkbox, 14)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { dismiss(); accept(checked) }) {
                        Label(action, 15, color = if (destructive) danger else green, bold = true)
                    }
                },
                dismissButton = if (!cancellable) null else {
                    { TextButton(onClick = ::dismiss) { Label("取消", 15, color = muted) } }
                }
            )
        }
    }

    fun input(
        title: String,
        label: String,
        initial: String,
        validate: (String) -> String?,
        resetReading: (() -> Unit)? = null,
        save: (String) -> Unit
    ) {
        current = {
            var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
                mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
            }
            val focus = remember { FocusRequester() }
            val trimmed = field.text.trim()
            val error = if (trimmed.isEmpty()) null else validate(trimmed)
            val valid = trimmed.isNotEmpty() && error == null
            fun commit() {
                if (valid) {
                    dismiss()
                    save(trimmed)
                }
            }
            EditorDialog(title, ::dismiss, valid, ::commit) {
                OutlinedTextField(field, { field = it }, singleLine = true,
                    label = { Text(label) }, isError = error != null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { commit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus))
                LaunchedEffect(Unit) { focus.requestFocus() }
                if (error != null) Label(error, 13, color = danger)
                if (resetReading != null) {
                    TextButton(onClick = { dismiss(); resetReading() }) { Label("恢复原读音", 14, color = green) }
                }
            }
        }
    }
}

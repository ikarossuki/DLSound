package com.github.anrimian.musicplayer.ui.v12

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.github.anrimian.musicplayer.R

/** The action owns its icon. A playlist name, reading or translated label never identifies a command. */
internal class SheetAction(
    val label: String,
    @param:DrawableRes val icon: Int? = null,
    val run: () -> Unit
)

internal class Options(
    val title: String,
    val actions: List<SheetAction>,
    val selected: Int? = null
) {
    constructor(title: String, labels: List<String>, selected: Int, pick: (Int) -> Unit) :
        this(title, labels.mapIndexed { index, label -> SheetAction(label) { pick(index) } }, selected)

    val useIconColumn = actions.any { it.icon != null }
}

@Composable
internal fun OptionsSheet(options: Options, close: () -> Unit) {
    Sheet(close) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(options.title, 18, Modifier.weight(1f), bold = true, lines = 2)
            Tool(R.drawable.dls_close, "关闭面板") { close() }
        }
        val choice = options.selected != null
        LazyColumn(if (choice) Modifier.selectableGroup() else Modifier) {
            itemsIndexed(options.actions) { index, action ->
                val checked = index == options.selected
                val pick = {
                    close()
                    action.run()
                }
                val touch = if (choice) {
                    Modifier.selectable(checked, role = Role.RadioButton, onClick = pick)
                } else {
                    Modifier.clickable(role = Role.Button, onClick = pick)
                }
                Row(
                    Modifier.fillMaxWidth().then(touch).heightIn(min = 54.dp)
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (options.useIconColumn) {
                        Box(Modifier.width(28.dp)) {
                            action.icon?.let { Glyph(it, 18) }
                        }
                    }
                    Label(action.label, 15, Modifier.weight(1f), color = if (checked) green else ink)
                    if (choice) RadioButton(selected = checked, onClick = null)
                }
            }
        }
    }
}

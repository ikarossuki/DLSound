package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

// Keep the artwork in focus. The same accent marks actions, selection and playback.
internal val Day = lightColorScheme(
    primary = Color(0xff176957), onPrimary = Color.White,
    primaryContainer = Color(0xffd8eee5), onPrimaryContainer = Color(0xff104f41),
    secondary = Color(0xff48665c), onSecondary = Color.White,
    secondaryContainer = Color(0xffe4eee9), onSecondaryContainer = Color(0xff25493e),
    background = Color(0xfffafbf9), onBackground = Color(0xff192420),
    surface = Color(0xfffafbf9), onSurface = Color(0xff192420),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xfff2f5f2),
    surfaceContainer = Color(0xffecf1ee), surfaceContainerHigh = Color(0xffe6ece8),
    surfaceContainerHighest = Color(0xffdfe7e2), surfaceVariant = Color(0xffe6ece8),
    onSurfaceVariant = Color(0xff56645e), outline = Color(0xff7c8c84), outlineVariant = Color(0xffdce4de),
    error = Color(0xffae343f)
)
internal val Night = darkColorScheme(
    primary = Color(0xff8bd9bb), onPrimary = Color(0xff0a3e31),
    primaryContainer = Color(0xff204d41), onPrimaryContainer = Color(0xffc9f5e3),
    secondary = Color(0xffadc9bd), onSecondary = Color(0xff203a31),
    secondaryContainer = Color(0xff29423a), onSecondaryContainer = Color(0xffc4e7d9),
    background = Color(0xff121715), onBackground = Color(0xffe9f0eb),
    surface = Color(0xff121715), onSurface = Color(0xffe9f0eb),
    surfaceContainerLowest = Color(0xff0c100e), surfaceContainerLow = Color(0xff19201d),
    surfaceContainer = Color(0xff202925), surfaceContainerHigh = Color(0xff27332d),
    surfaceContainerHighest = Color(0xff323e39), surfaceVariant = Color(0xff27332d),
    onSurfaceVariant = Color(0xffacbcb4), outline = Color(0xff86968e), outlineVariant = Color(0xff323e39),
    error = Color(0xffffa3ac)
)

internal val panel @Composable get() = MaterialTheme.colorScheme.surfaceContainer
internal val accentPanel @Composable get() = MaterialTheme.colorScheme.primaryContainer
internal val onAccent @Composable get() = MaterialTheme.colorScheme.onPrimary

@Composable
internal fun Segments(
    labels: List<String>,
    active: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit
) {
    Row(modifier.selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { index, label ->
            val checked = index == active
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .selectable(checked, role = Role.Tab, onClick = { onSelect(index) })
                    .heightIn(min = 48.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.fillMaxWidth().background(
                        if (checked) accentPanel else Color.Transparent, RoundedCornerShape(12.dp)
                    ).padding(horizontal = 3.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Label(label, 14, color = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else muted, bold = checked, lines = 1)
                }
            }
        }
    }
}

package org.leanbitlab.files2.ui.dialogs

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkMotion
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

internal class IconChip<T>(val value: T, val label: String, val icon: @Composable (Color) -> Unit)

/** Icon-only chips; the selected one widens to show its caption. The label is also the accessibility description. */
@Composable
internal fun <T> IconChipGroup(items: List<IconChip<T>>, selected: T, onSelect: (T) -> Unit) {
    val colors = LocalPaperInkColors.current
    val selPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val selBg = lerp(selPal.bg, selPal.border, if (colors.isDark) 0.36f else 0.20f)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { chip ->
            val active = chip.value == selected
            val weight by animateFloatAsState(if (active) 2.2f else 1f, tween(PaperInkMotion.EnterMs), label = "chipWeight")
            val tint = if (active) selPal.text else colors.ink
            Row(
                modifier = Modifier
                    .weight(weight)
                    .heightIn(min = 44.dp)
                    .clip(PaperInkShapes.chip)
                    .background(if (active) selBg else colors.surface)
                    .clickable(role = Role.RadioButton, onClickLabel = chip.label) { onSelect(chip.value) }
                    .semantics { contentDescription = chip.label; this.selected = active }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                chip.icon(tint)
                if (active) {
                    Spacer(Modifier.width(6.dp))
                    BasicText(chip.label, style = PaperInkType.label.copy(color = tint), maxLines = 1)
                }
            }
        }
    }
}

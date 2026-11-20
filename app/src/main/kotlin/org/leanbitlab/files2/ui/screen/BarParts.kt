package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import org.leanbitlab.files2.ui.icons.CheckIcon
import org.leanbitlab.files2.ui.icons.SortIcon
import org.leanbitlab.files2.ui.state.SortSpec
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

/** Round icon-only button; [label] is the accessibility name. [icon] receives the tint to draw with. */
@Composable
fun IconAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    icon: @Composable (Color) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(PaperInkShapes.pill)
            .then(if (filled) Modifier.background(colors.inverseBg) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        icon(if (filled) colors.inverseInk else colors.ink)
    }
}

/** Rounded bar floating above the bottom edge; shared by the browse, selection and clipboard bars. */
@Composable
fun FloatingBar(content: @Composable RowScope.() -> Unit) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .shadow(6.dp, PaperInkShapes.bar)
            .background(colors.surfaceRaised, PaperInkShapes.bar)
            .border(1.dp, colors.hairline, PaperInkShapes.bar)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

private val SORT_FIELDS = listOf(
    SortSpec.FIELD_NAME to "NAME",
    SortSpec.FIELD_SIZE to "SIZE",
    SortSpec.FIELD_MTIME to "DATE",
    SortSpec.FIELD_EXT to "TYPE",
)

/** Sort icon that opens a dropdown above it: one field plus a direction. */
@Composable
fun SortMenuButton(field: Int, desc: Boolean, onSelect: (Int, Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(label = "Sort", onClick = { open = true }) { SortIcon(tint = it, size = 18.dp) }
        if (open) {
            val lift = with(LocalDensity.current) { 52.dp.roundToPx() }
            Popup(
                alignment = Alignment.BottomEnd,
                offset = IntOffset(0, -lift),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                SortMenu(field, desc) { f, d ->
                    open = false
                    onSelect(f, d)
                }
            }
        }
    }
}

@Composable
private fun SortMenu(field: Int, desc: Boolean, onSelect: (Int, Boolean) -> Unit) {
    val colors = LocalPaperInkColors.current
    Column(
        modifier = Modifier
            .width(208.dp)
            .shadow(10.dp, PaperInkShapes.button)
            .background(colors.surfaceRaised, PaperInkShapes.button)
            .border(1.dp, colors.hairline, PaperInkShapes.button)
            .padding(vertical = 6.dp),
    ) {
        BasicText(
            "SORT BY",
            style = PaperInkType.label.copy(color = colors.inkMuted),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        SORT_FIELDS.forEach { (f, name) -> MenuRow(name, checked = f == field) { onSelect(f, desc) } }
        Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(colors.hairline))
        MenuRow("ASCENDING", checked = !desc) { onSelect(field, false) }
        MenuRow("DESCENDING", checked = desc) { onSelect(field, true) }
    }
}

@Composable
private fun MenuRow(label: String, checked: Boolean, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            label,
            style = (if (checked) PaperInkType.bodyStrong else PaperInkType.body).copy(color = colors.ink),
            modifier = Modifier.weight(1f),
        )
        if (checked) CheckIcon(tint = colors.ink, size = 18.dp) else Spacer(Modifier.size(18.dp))
    }
}

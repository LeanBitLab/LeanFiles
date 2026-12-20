package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.ui.dialogs.FolderMenuRow
import org.leanbitlab.files2.ui.icons.DownIcon
import org.leanbitlab.files2.ui.icons.StorageIcon
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkElevation
import org.leanbitlab.files2.ui.theme.PaperInkShapes

/** Storage icon in a dual-pane header: lists Home and the available volumes for that pane only. */
@Composable
internal fun PaneVolumeButton(ink: Color, volumes: List<StorageVolume>, onSelect: (String) -> Unit) {
    val colors = LocalPaperInkColors.current
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .padding(start = 6.dp)
            .height(28.dp)
            .clip(PaperInkShapes.chip)
            .background(colors.surfaceRaised)
            .clickable(role = Role.Button, onClickLabel = "Choose storage") { open = true }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StorageIcon(tint = ink, size = 16.dp)
        DownIcon(tint = ink, size = 12.dp)
        if (open) {
            Popup(
                alignment = Alignment.TopStart,
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                Column(
                    modifier = Modifier
                        .width(240.dp)
                        .shadow(PaperInkElevation.overlay, PaperInkShapes.dialog)
                        .background(colors.surfaceRaised, PaperInkShapes.dialog)
                        .padding(vertical = 6.dp),
                ) {
                    FolderMenuRow("Home", "home:") { open = false; onSelect("home:") }
                    volumes.filter { it.isAvailable }.forEach { v ->
                        FolderMenuRow(v.name, v.path) { open = false; onSelect(v.path) }
                    }
                }
            }
        }
    }
}

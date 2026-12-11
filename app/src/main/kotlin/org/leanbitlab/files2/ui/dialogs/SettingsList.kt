package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.ui.icons.BrightnessIcon
import org.leanbitlab.files2.ui.icons.ChevronRightIcon
import org.leanbitlab.files2.ui.icons.InfoIcon
import org.leanbitlab.files2.ui.icons.PlusIcon
import org.leanbitlab.files2.ui.icons.SettingsIcon
import org.leanbitlab.files2.ui.icons.ShareIcon
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType

internal enum class SettingsTab(val label: String, val category: FileCategory) {
    THEME("THEME", FileCategory.AUDIO),
    GENERAL("GENERAL", FileCategory.DOCUMENTS),
    ABOUT("ABOUT", FileCategory.CODE),
    WHATS_NEW("WHAT'S NEW", FileCategory.ARCHIVES),
    SUPPORT("SUPPORT", FileCategory.IMAGES),
}

private val GroupOuter = 22.dp
private val GroupInner = 6.dp

/** Android-style settings home: sections as rounded rows in two groups, each with a pastel icon chip. */
@Composable
internal fun SettingsList(summaries: Map<SettingsTab, String>, onOpen: (SettingsTab) -> Unit) {
    val groups = listOf(
        listOf(SettingsTab.THEME, SettingsTab.GENERAL),
        listOf(SettingsTab.ABOUT, SettingsTab.WHATS_NEW, SettingsTab.SUPPORT),
    )
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        groups.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                group.forEachIndexed { i, tab ->
                    val shape = RoundedCornerShape(
                        topStart = if (i == 0) GroupOuter else GroupInner,
                        topEnd = if (i == 0) GroupOuter else GroupInner,
                        bottomStart = if (i == group.lastIndex) GroupOuter else GroupInner,
                        bottomEnd = if (i == group.lastIndex) GroupOuter else GroupInner,
                    )
                    SettingsListRow(tab, summaries[tab].orEmpty(), shape) { onOpen(tab) }
                }
            }
        }
    }
}

@Composable
private fun SettingsListRow(tab: SettingsTab, summary: String, shape: RoundedCornerShape, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val pal = FileCategoryColors.paletteFor(tab.category, colors.isDark)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(shape)
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(42.dp).background(pal.bg, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            SettingsTabIcon(tab, pal.text)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            BasicText(tab.label, style = PaperInkType.bodyStrong.copy(color = colors.ink), maxLines = 1)
            if (summary.isNotEmpty()) {
                BasicText(
                    summary,
                    style = PaperInkType.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        ChevronRightIcon(tint = colors.inkMuted, iconSize = 16.dp)
    }
}

@Composable
internal fun SettingsTabIcon(tab: SettingsTab, tint: Color) {
    when (tab) {
        SettingsTab.THEME -> BrightnessIcon(tint = tint, size = 20.dp)
        SettingsTab.GENERAL -> SettingsIcon(tint = tint, size = 20.dp)
        SettingsTab.ABOUT -> InfoIcon(tint = tint, iconSize = 20.dp)
        SettingsTab.WHATS_NEW -> PlusIcon(tint = tint, size = 20.dp)
        SettingsTab.SUPPORT -> ShareIcon(tint = tint, size = 20.dp)
    }
}

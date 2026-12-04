package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.ui.state.SortSpec
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType
import org.leanbitlab.files2.ui.theme.ThemeChoice

internal val SettingsCardShape = RoundedCornerShape(12.dp)

data class GeneralSettingsState(
    val viewMode: ViewMode = ViewMode.LIST,
    val sortField: Int = SortSpec.FIELD_NAME,
    val showHidden: Boolean = false,
    val dirsFirst: Boolean = true,
)

@Composable
internal fun ThemeSettingsContent(current: ThemeChoice, onSelect: (ThemeChoice) -> Unit) {
    val colors = LocalPaperInkColors.current
    val selPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val selBg = lerp(selPal.bg, selPal.border, if (colors.isDark) 0.36f else 0.20f)
    val options = listOf(
        ThemeChoice.SYSTEM to "SYSTEM DEFAULT",
        ThemeChoice.DARK to "DARK MODE",
        ThemeChoice.LIGHT to "LIGHT MODE",
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText("APPEARANCE", style = PaperInkType.label.copy(color = colors.inkMuted))
        options.forEach { (choice, label) ->
            val isSelected = choice == current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(SettingsCardShape)
                    .background(if (isSelected) selBg else colors.surface)
                    .clickable(role = Role.RadioButton) { onSelect(choice) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    label,
                    style = PaperInkType.bodyStrong.copy(color = if (isSelected) selPal.text else colors.ink),
                )
            }
        }
    }
}

@Composable
internal fun GeneralSettingsContent(
    state: GeneralSettingsState,
    onSelectViewMode: (ViewMode) -> Unit,
    onSelectSortField: (Int) -> Unit,
    onToggleShowHidden: () -> Unit,
    onToggleDirsFirst: () -> Unit,
    onClearThumbnailCache: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText("VIEW MODE", style = PaperInkType.label.copy(color = colors.inkMuted))
        CompactChipGroup(
            items = ViewMode.entries.map { it to it.name },
            selected = state.viewMode,
            onSelect = onSelectViewMode,
        )
        BasicText("DEFAULT SORT", style = PaperInkType.label.copy(color = colors.inkMuted))
        CompactChipGroup(
            items = listOf(
                SortSpec.FIELD_NAME to "NAME",
                SortSpec.FIELD_SIZE to "SIZE",
                SortSpec.FIELD_MTIME to "DATE",
                SortSpec.FIELD_EXT to "TYPE",
            ),
            selected = state.sortField,
            onSelect = onSelectSortField,
        )
        BasicText("BROWSING", style = PaperInkType.label.copy(color = colors.inkMuted))
        Column(
            modifier = Modifier.fillMaxWidth().clip(SettingsCardShape).background(colors.surface),
        ) {
            CompactToggleRow("Show hidden files", state.showHidden, onToggleShowHidden)
            Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(colors.hairline))
            CompactToggleRow("Folders first", state.dirsFirst, onToggleDirsFirst)
        }
        BasicText("STORAGE & CACHE", style = PaperInkType.label.copy(color = colors.inkMuted))
        CompactActionRow("Clear thumbnail cache", "CLEAR", onClearThumbnailCache)
    }
}

@Composable
private fun <T> CompactChipGroup(items: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val colors = LocalPaperInkColors.current
    val selPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val selBg = lerp(selPal.bg, selPal.border, if (colors.isDark) 0.36f else 0.20f)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (value, label) ->
            val active = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 36.dp)
                    .clip(PaperInkShapes.chip)
                    .background(if (active) selBg else colors.surface)
                    .clickable(role = Role.Button) { onSelect(value) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(label, style = PaperInkType.label.copy(color = if (active) selPal.text else colors.ink), maxLines = 1)
            }
        }
    }
}

@Composable
private fun CompactToggleRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val selPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val onBg = lerp(selPal.bg, selPal.border, if (colors.isDark) 0.36f else 0.20f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(role = Role.Switch, onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = PaperInkType.body.copy(color = colors.ink))
        Box(
            modifier = Modifier
                .clip(PaperInkShapes.chip)
                .background(if (checked) onBg else colors.surfaceRaised)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            BasicText(
                if (checked) "ON" else "OFF",
                style = PaperInkType.label.copy(color = if (checked) selPal.text else colors.inkMuted),
            )
        }
    }
}

@Composable
private fun CompactActionRow(label: String, actionLabel: String, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(SettingsCardShape)
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = PaperInkType.body.copy(color = colors.ink))
        Box(
            modifier = Modifier
                .clip(PaperInkShapes.chip)
                .background(colors.surfaceRaised)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            BasicText(actionLabel, style = PaperInkType.label.copy(color = colors.ink))
        }
    }
}

@Composable
internal fun AboutSettingsContent() {
    val colors = LocalPaperInkColors.current
    val pal = FileCategoryColors.paletteFor(FileCategory.CODE, colors.isDark)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.fillMaxWidth().clip(SettingsCardShape).background(pal.bg).padding(14.dp)) {
            BasicText("LeanFiles", style = PaperInkType.title.copy(color = pal.text))
            BasicText("by LeanBitLab", style = PaperInkType.body.copy(color = pal.text.copy(alpha = 0.8f)))
            Spacer(modifier = Modifier.height(4.dp))
            BasicText("Version 1.0.0", style = PaperInkType.meta.copy(color = pal.text.copy(alpha = 0.72f)))
        }
        Column(
            modifier = Modifier.fillMaxWidth().clip(SettingsCardShape).background(colors.surface).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText("ARCHITECTURE", style = PaperInkType.label.copy(color = colors.inkMuted))
            BasicText(
                "Offline-first Android file manager with Zig core (v0.17.1), 16 KB ELF alignment, SQLite WAL metadata, and trigram search.",
                style = PaperInkType.meta.copy(color = colors.inkMuted),
            )
        }
    }
}

@Composable
internal fun WhatsNewSettingsContent() {
    val colors = LocalPaperInkColors.current
    val dotColor = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.IMAGES, colors.isDark), colors.isDark)
    val highlights = listOf(
        "Home Startup & Bottom Breadcrumbs: Instant categorized Home view and one-handed bottom bar.",
        "Pastel Category Accents: Soft pastel icons, tabs, selections, and storage breakdown.",
        "Virtual Archive & Trash Tabs: Browse archives and restore deleted entries directly.",
        "Built-in Viewers & Tools: Image, video, audio, PDF, text/hex editor, analyzer, and finder.",
    )
    Column(
        modifier = Modifier.fillMaxWidth().clip(SettingsCardShape).background(colors.surface).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText("RECENT UPDATES", style = PaperInkType.label.copy(color = colors.inkMuted))
        highlights.forEach { text ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Box(modifier = Modifier.padding(top = 7.dp).size(6.dp).background(dotColor, PaperInkShapes.pill))
                Spacer(modifier = Modifier.width(10.dp))
                BasicText(text, style = PaperInkType.body.copy(color = colors.ink))
            }
        }
    }
}

@Composable
internal fun SupportSettingsContent() {
    val colors = LocalPaperInkColors.current
    val pal = FileCategoryColors.paletteFor(FileCategory.IMAGES, colors.isDark)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(SettingsCardShape).background(pal.bg).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BasicText("SUPPORT & PRIVACY", style = PaperInkType.label.copy(color = pal.text))
            BasicText("100% offline. Zero network permissions, zero analytics, zero trackers.", style = PaperInkType.body.copy(color = pal.text))
        }
        Column(
            modifier = Modifier.fillMaxWidth().clip(SettingsCardShape).background(colors.surface).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText("LICENSE & SOURCE", style = PaperInkType.label.copy(color = colors.inkMuted))
            BasicText("Open source under the GNU General Public License v3.0 (GPL-3.0).", style = PaperInkType.body.copy(color = colors.ink))
            BasicText("github.com/leanbitlab/leanfiles", style = PaperInkType.meta.copy(color = colors.inkMuted))
        }
    }
}

package org.leanbitlab.files2.ui.dialogs

import androidx.compose.ui.graphics.Color
import org.leanbitlab.files2.ui.icons.DeleteIcon
import org.leanbitlab.files2.ui.screen.glyphLines
import org.leanbitlab.files2.ui.icons.EyeIcon
import org.leanbitlab.files2.ui.icons.FileSheetIcon
import org.leanbitlab.files2.ui.icons.FolderIcon
import org.leanbitlab.files2.ui.icons.MoonIcon
import org.leanbitlab.files2.ui.icons.SortIcon
import org.leanbitlab.files2.ui.icons.StorageIcon
import org.leanbitlab.files2.ui.icons.SunIcon
import org.leanbitlab.files2.ui.icons.SystemThemeIcon
import org.leanbitlab.files2.ui.icons.ViewModeIcon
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
import org.leanbitlab.files2.ui.state.TrashRetention
import org.leanbitlab.files2.ui.theme.ThemeChoice

internal val SettingsCardShape = PaperInkShapes.button

data class GeneralSettingsState(
    val viewMode: ViewMode = ViewMode.LIST,
    val sortField: Int = SortSpec.FIELD_NAME,
    val showHidden: Boolean = false,
    val dirsFirst: Boolean = true,
    val trashRetention: TrashRetention = TrashRetention.DEFAULT,
)

@Composable
internal fun ThemeSettingsContent(current: ThemeChoice, onSelect: (ThemeChoice) -> Unit) {
    IconChipGroup(
        items = listOf(
            IconChip(ThemeChoice.SYSTEM, "SYSTEM") { SystemThemeIcon(tint = it) },
            IconChip(ThemeChoice.DARK, "DARK") { MoonIcon(tint = it) },
            IconChip(ThemeChoice.LIGHT, "LIGHT") { SunIcon(tint = it) },
        ),
        selected = current,
        onSelect = onSelect,
    )
}

@Composable
internal fun GeneralSettingsContent(
    state: GeneralSettingsState,
    onSelectViewMode: (ViewMode) -> Unit,
    onSelectSortField: (Int) -> Unit,
    onToggleShowHidden: () -> Unit,
    onToggleDirsFirst: () -> Unit,
    onClearThumbnailCache: () -> Unit,
    onSelectTrashRetention: (TrashRetention) -> Unit = {},
) {
    val colors = LocalPaperInkColors.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText("VIEW MODE", style = PaperInkType.label.copy(color = colors.inkMuted))
        IconChipGroup(
            items = ViewMode.entries.map { mode ->
                IconChip(mode, mode.name) { ViewModeIcon(tint = it, grid = mode == ViewMode.GRID, lines = mode.glyphLines()) }
            },
            selected = state.viewMode,
            onSelect = onSelectViewMode,
        )
        BasicText("DEFAULT SORT", style = PaperInkType.label.copy(color = colors.inkMuted))
        IconChipGroup(
            items = listOf(
                IconChip(SortSpec.FIELD_NAME, "NAME") { SortIcon(tint = it) },
                IconChip(SortSpec.FIELD_SIZE, "SIZE") { StorageIcon(tint = it) },
                IconChip(SortSpec.FIELD_MTIME, "DATE") { ViewModeIcon(tint = it, grid = false, lines = 3) },
                IconChip(SortSpec.FIELD_EXT, "TYPE") { FileSheetIcon(tint = it, extTag = "") },
            ),
            selected = state.sortField,
            onSelect = onSelectSortField,
        )
        Column(
            modifier = Modifier.fillMaxWidth().clip(SettingsCardShape).background(colors.surface),
        ) {
            CompactToggleRow("Hidden files", { EyeIcon(tint = it, visible = state.showHidden) }, state.showHidden, onToggleShowHidden)
            Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(colors.hairline))
            CompactToggleRow("Folders first", { FolderIcon(tint = it) }, state.dirsFirst, onToggleDirsFirst)
        }
        BasicText("TRASH AUTO-DELETE", style = PaperInkType.label.copy(color = colors.inkMuted))
        IconChipGroup(
            items = TrashRetention.entries.map { r ->
                IconChip(r, r.label) { BasicText(r.glyph, style = PaperInkType.label.copy(color = it), maxLines = 1) }
            },
            selected = state.trashRetention,
            onSelect = onSelectTrashRetention,
        )
        CompactActionRow("Thumbnail cache", "CLEAR", icon = { DeleteIcon(tint = it) }, onClick = onClearThumbnailCache)
    }
}

@Composable
private fun CompactToggleRow(label: String, icon: @Composable (Color) -> Unit, checked: Boolean, onToggle: () -> Unit) {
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            icon(colors.ink)
            BasicText(label, style = PaperInkType.body.copy(color = colors.ink))
        }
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
internal fun CompactActionRow(label: String, actionLabel: String, icon: (@Composable (Color) -> Unit)? = null, onClick: () -> Unit) {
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            icon?.invoke(colors.ink)
            BasicText(label, style = PaperInkType.body.copy(color = colors.ink))
        }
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
        BasicText("SPONSOR", style = PaperInkType.label.copy(color = colors.inkMuted))
        LinkRow("GitHub Sponsors", SPONSORS_URL)
        LinkRow("Open Collective", OPEN_COLLECTIVE_URL)
    }
}

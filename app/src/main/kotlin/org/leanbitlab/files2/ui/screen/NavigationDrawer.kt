package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.Bookmark
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.ui.icons.BookmarkIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.DeleteIcon
import org.leanbitlab.files2.ui.icons.PlusIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.icons.SettingsIcon
import org.leanbitlab.files2.ui.icons.StorageIcon
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val DrawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)

@Composable
fun NavigationDrawer(
    volumes: List<StorageVolume>,
    bookmarks: List<Bookmark>,
    tabs: List<TabItem>,
    activeTabIndex: Int,
    currentPath: String,
    onNavigateToPath: (String) -> Unit,
    onSelectTab: (Int) -> Unit,
    onCloseTab: (Int) -> Unit,
    onNewTab: () -> Unit,
    onOpenTrash: () -> Unit,
    onAnalyze: () -> Unit,
    onFindInFiles: () -> Unit,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    val scrollState = rememberScrollState()

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                )
                .semantics { contentDescription = "Dismiss drawer" }
        )
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 320.dp)
                .fillMaxWidth(0.82f)
                .background(colors.surface, DrawerShape)
                .safeDrawingPadding()
                .verticalScroll(scrollState)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    BasicText("LeanFiles", style = PaperInkType.title.copy(color = colors.ink))
                    Spacer(modifier = Modifier.height(2.dp))
                    BasicText("by LeanBitLab", style = PaperInkType.meta.copy(color = colors.inkMuted))
                }
            }
            HairlineDivider()
            DrawerSectionHeader("STORAGE VOLUMES")
            volumes.forEach { vol ->
                DrawerItemRow(
                    label = vol.name,
                    subtext = if (vol.isAvailable) vol.path else "NOT MOUNTED",
                    isSelected = currentPath.startsWith(vol.path),
                    enabled = vol.isAvailable,
                    leading = { StorageIcon(tint = if (vol.isAvailable) Color(0xFF7D9BC4) else colors.inkMuted, size = 18.dp) },
                    onClick = { if (vol.isAvailable) { onNavigateToPath(vol.path); onClose() } }
                )
            }
            HairlineDivider()
            DrawerSectionHeader("BOOKMARKS")
            bookmarks.forEach { bm ->
                DrawerItemRow(
                    label = bm.name,
                    subtext = bm.path,
                    isSelected = false,
                    leading = { BookmarkIcon(tint = Color(0xFFC8A367), size = 18.dp) },
                    onClick = { onNavigateToPath(bm.path); onClose() }
                )
            }
            HairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText("OPEN TABS (${tabs.size})", style = PaperInkType.label.copy(color = colors.inkMuted))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(PaperInkShapes.pill)
                        .background(colors.surfaceRaised)
                        .clickable { onNewTab(); onClose() }
                        .semantics { contentDescription = "New tab" },
                    contentAlignment = Alignment.Center,
                ) {
                    PlusIcon(tint = colors.ink, size = 16.dp)
                }
            }
            tabs.forEach { tab ->
                DrawerTabRow(
                    tab = tab,
                    isActive = tab.tabIndex == activeTabIndex,
                    canClose = tabs.size > 1,
                    onClick = { onSelectTab(tab.tabIndex); onClose() },
                    onCloseTab = { onCloseTab(tab.tabIndex) }
                )
            }
            HairlineDivider()
            DrawerSectionHeader("SYSTEM")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconAction(
                    label = "Trash inspector",
                    onClick = { onOpenTrash(); onClose() },
                ) { DeleteIcon(tint = Color(0xFFD68A82), size = 20.dp) }
                IconAction(
                    label = "Analyze storage",
                    enabled = !currentPath.startsWith("saf:"),
                    onClick = { onAnalyze(); onClose() },
                ) { StorageIcon(tint = Color(0xFFA38EC4), size = 20.dp) }
                IconAction(
                    label = "Find in files",
                    enabled = !currentPath.startsWith("saf:"),
                    onClick = { onFindInFiles(); onClose() },
                ) { SearchIcon(tint = Color(0xFF6FAFA6), size = 20.dp) }
                IconAction(
                    label = "Settings",
                    onClick = { onOpenSettings(); onClose() },
                ) { SettingsIcon(tint = Color(0xFF8AA899), size = 20.dp) }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun HairlineDivider() {
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun DrawerSectionHeader(title: String) {
    val colors = LocalPaperInkColors.current
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        BasicText(title, style = PaperInkType.label.copy(color = colors.inkMuted))
    }
}

@Composable
private fun DrawerItemRow(
    label: String,
    subtext: String,
    isSelected: Boolean,
    enabled: Boolean = true,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val rowShape = RoundedCornerShape(10.dp)
    val rowModifier = if (isSelected) {
        Modifier.background(colors.surfaceRaised, rowShape)
    } else Modifier
    val labelColor = if (!enabled) colors.inkMuted else colors.ink
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .heightIn(min = 48.dp)
            .then(rowModifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(label, style = PaperInkType.body.copy(color = labelColor), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(subtext, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DrawerTabRow(
    tab: TabItem,
    isActive: Boolean,
    canClose: Boolean,
    onClick: () -> Unit,
    onCloseTab: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val rowShape = RoundedCornerShape(10.dp)
    val rowModifier = if (isActive) {
        Modifier.background(colors.surfaceRaised, rowShape)
    } else Modifier
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .heightIn(min = 44.dp)
            .then(rowModifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText("TAB ${tab.tabIndex + 1} · ${tab.displayName}", style = PaperInkType.body.copy(color = colors.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(tab.path, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (canClose) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(PaperInkShapes.pill)
                    .background(colors.surfaceRaised)
                    .clickable(onClick = onCloseTab)
                    .semantics { contentDescription = "Close tab" },
                contentAlignment = Alignment.Center
            ) {
                CloseIcon(tint = colors.ink, size = 14.dp)
            }
        }
    }
}

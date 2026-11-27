package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
private val CardShape = RoundedCornerShape(12.dp)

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
    val isSaf = currentPath.startsWith("saf:")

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
                .semantics { contentDescription = "Dismiss drawer" },
        )
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 320.dp)
                .fillMaxWidth(0.84f)
                .background(colors.surface, DrawerShape)
                .safeDrawingPadding()
                .verticalScroll(scrollState),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                BasicText("LeanFiles", style = PaperInkType.title.copy(color = colors.ink))
                Spacer(modifier = Modifier.height(2.dp))
                BasicText("by LeanBitLab", style = PaperInkType.meta.copy(color = colors.inkMuted))
            }
            HairlineDivider()
            DrawerSectionHeader("STORAGE VOLUMES")
            DrawerItemRow(
                label = "Home",
                subtext = "Categorized files",
                isSelected = currentPath == "home:",
                leading = { StorageIcon(tint = colors.ink, size = 18.dp) },
                onClick = { onNavigateToPath("home:"); onClose() },
            )
            volumes.forEach { vol ->
                val selected = currentPath.startsWith(vol.path)
                DrawerItemRow(
                    label = vol.name,
                    subtext = if (vol.isAvailable) vol.path else "NOT MOUNTED",
                    isSelected = selected,
                    enabled = vol.isAvailable,
                    leading = {
                        StorageIcon(
                            tint = if (vol.isAvailable) colors.ink else colors.inkFaint,
                            size = 18.dp,
                        )
                    },
                    onClick = { if (vol.isAvailable) { onNavigateToPath(vol.path); onClose() } },
                )
            }
            HairlineDivider()
            DrawerSectionHeader("BOOKMARKS")
            bookmarks.forEach { bm ->
                DrawerItemRow(
                    label = bm.name,
                    subtext = bm.path,
                    isSelected = currentPath == bm.path,
                    leading = { BookmarkIcon(tint = colors.inkMuted, size = 18.dp) },
                    onClick = { onNavigateToPath(bm.path); onClose() },
                )
            }
            HairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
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
                    PlusIcon(tint = colors.ink, size = 14.dp)
                }
            }
            tabs.forEach { tab ->
                DrawerTabRow(
                    tab = tab,
                    isActive = tab.tabIndex == activeTabIndex,
                    canClose = tabs.size > 1,
                    onClick = { onSelectTab(tab.tabIndex); onClose() },
                    onCloseTab = { onCloseTab(tab.tabIndex) },
                )
            }
            HairlineDivider()
            DrawerSectionHeader("TOOLS & SETTINGS")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DrawerToolTile(
                        label = "Trash",
                        description = "Trash inspector",
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenTrash(); onClose() },
                    ) { DeleteIcon(tint = colors.ink, size = 18.dp) }
                    DrawerToolTile(
                        label = "Analyze",
                        description = "Analyze storage",
                        enabled = !isSaf,
                        modifier = Modifier.weight(1f),
                        onClick = { onAnalyze(); onClose() },
                    ) { StorageIcon(tint = colors.ink, size = 18.dp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DrawerToolTile(
                        label = "Find",
                        description = "Find in files",
                        enabled = !isSaf,
                        modifier = Modifier.weight(1f),
                        onClick = { onFindInFiles(); onClose() },
                    ) { SearchIcon(tint = colors.ink, size = 18.dp) }
                    DrawerToolTile(
                        label = "Settings",
                        description = "Settings",
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenSettings(); onClose() },
                    ) { SettingsIcon(tint = colors.ink, size = 18.dp) }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun HairlineDivider() {
    val colors = LocalPaperInkColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .height(1.dp)
            .background(colors.hairline),
    )
}

@Composable
private fun DrawerSectionHeader(title: String) {
    val colors = LocalPaperInkColors.current
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        BasicText(title, style = PaperInkType.label.copy(color = colors.inkMuted))
    }
}

@Composable
private fun DrawerToolTile(
    label: String,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(CardShape)
            .alpha(if (enabled) 1f else 0.35f)
            .background(colors.surfaceRaised)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = description
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(modifier = Modifier.width(8.dp))
        BasicText(
            text = label,
            style = PaperInkType.bodyStrong.copy(color = colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
    val rowMod = if (isSelected) Modifier.background(colors.surfaceRaised, CardShape) else Modifier
    val labelColor = if (enabled) colors.ink else colors.inkFaint
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .heightIn(min = 48.dp)
            .clip(CardShape)
            .then(rowMod)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                label,
                style = (if (isSelected) PaperInkType.bodyStrong else PaperInkType.body).copy(color = labelColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
    val rowMod = if (isActive) Modifier.background(colors.surfaceRaised, CardShape) else Modifier
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .heightIn(min = 44.dp)
            .clip(CardShape)
            .then(rowMod)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                "TAB ${tab.tabIndex + 1} · ${tab.displayName}",
                style = (if (isActive) PaperInkType.bodyStrong else PaperInkType.body).copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(tab.path, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (canClose) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(PaperInkShapes.pill)
                    .background(colors.surfaceSubtle)
                    .clickable(onClick = onCloseTab)
                    .semantics { contentDescription = "Close tab" },
                contentAlignment = Alignment.Center,
            ) {
                CloseIcon(tint = colors.ink, size = 14.dp)
            }
        }
    }
}

package org.leanbitlab.files2.ui.screen

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.Bookmark
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.ui.icons.AnalyzeIcon
import org.leanbitlab.files2.ui.icons.BookmarkIcon
import org.leanbitlab.files2.ui.icons.DeleteIcon
import org.leanbitlab.files2.ui.icons.LauncherFolderGlyph
import org.leanbitlab.files2.ui.icons.PlusIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.icons.SettingsIcon
import org.leanbitlab.files2.ui.icons.StorageIcon
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkMotion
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
    onAddFolder: () -> Unit = {},
    onRemoveBookmark: (String) -> Unit = {},
    onRemoveFolder: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    visibilityScope: AnimatedVisibilityScope? = null,
) {
    val colors = LocalPaperInkColors.current
    val scrollState = rememberScrollState()
    val isSaf = currentPath.startsWith("saf:")
    val panelAnimMod = visibilityScope?.run {
        Modifier.animateEnterExit(
            enter = slideInHorizontally(tween(PaperInkMotion.EnterMs)) { -it / 4 } + fadeIn(tween(PaperInkMotion.EnterMs)),
            exit = slideOutHorizontally(tween(PaperInkMotion.ExitMs)) { -it / 4 } + fadeOut(tween(PaperInkMotion.ExitMs)),
        )
    } ?: Modifier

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
                .then(panelAnimMod)
                .fillMaxHeight()
                .widthIn(max = 320.dp)
                .fillMaxWidth(0.84f)
                .background(colors.surface, DrawerShape)
                .safeDrawingPadding()
                .verticalScroll(scrollState),
        ) {
            val homePal = FileCategoryColors.uiAccentPalette(colors.isDark)
            val volPal = FileCategoryColors.paletteFor(FileCategory.IMAGES, colors.isDark)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFDDD0B6)),
                    contentAlignment = Alignment.Center,
                ) {
                    LauncherFolderGlyph(size = 36.dp)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    BasicText("LeanFiles", style = PaperInkType.title.copy(color = colors.ink))
                    BasicText("by LeanBitLab", style = PaperInkType.meta.copy(color = colors.inkMuted))
                }
            }
            var asking by remember { mutableStateOf<String?>(null) }
            val removeButton: @Composable (String, String, (String) -> Unit) -> Unit = { what, path, onRemove ->
                DrawerRemoveButton(
                    what = what,
                    asking = asking == path,
                    onAsk = { ask -> if (ask) asking = path else if (asking == path) asking = null },
                    onRemove = { asking = null; onRemove(path) },
                )
            }
            DrawerHairlineDivider()
            DrawerSectionHeader("STORAGE VOLUMES")
            DrawerItemRow(
                label = "Home",
                isSelected = currentPath == "home:",
                badgeColor = homePal.bg,
                leading = { StorageIcon(tint = homePal.text, size = 16.dp) },
                onClick = { onNavigateToPath("home:"); onClose() },
            )
            volumes.forEach { vol ->
                val selected = (currentPath == vol.path || currentPath.startsWith(vol.path.trimEnd('/') + "/"))
                DrawerItemRow(
                    label = vol.name,
                    subtext = if (vol.isAvailable) null else "NOT MOUNTED",
                    isSelected = selected,
                    enabled = vol.isAvailable,
                    badgeColor = if (vol.isAvailable) volPal.bg else colors.surfaceRaised,
                    leading = {
                        StorageIcon(
                            tint = if (vol.isAvailable) volPal.text else colors.inkFaint,
                            size = 16.dp,
                        )
                    },
                    trailing = { if (vol.id.startsWith("saf_")) removeButton("folder ${vol.name}", vol.path, onRemoveFolder) },
                    onClick = { if (vol.isAvailable) { onNavigateToPath(vol.path); onClose() } },
                )
            }
            DrawerItemRow(
                label = "Add folder",
                isSelected = false,
                badgeColor = colors.surfaceRaised,
                leading = { StorageIcon(tint = colors.inkMuted, size = 16.dp) },
                onClick = { onAddFolder(); onClose() },
            )
            DrawerHairlineDivider()
            DrawerSectionHeader("BOOKMARKS")
            val bmPal = FileCategoryColors.folderPalette(colors.isDark)
            bookmarks.forEach { bm ->
                DrawerItemRow(
                    label = bm.name,
                    isSelected = currentPath == bm.path,
                    badgeColor = bmPal.bg,
                    leading = { BookmarkIcon(tint = bmPal.text, size = 16.dp) },
                    trailing = { removeButton("bookmark ${bm.name}", bm.path, onRemoveBookmark) },
                    onClick = { onNavigateToPath(bm.path); onClose() },
                )
            }
            DrawerHairlineDivider()
            DrawerSectionHeader("TOOLS & SETTINGS")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val trashPal = FileCategoryColors.paletteFor(FileCategory.VIDEO, colors.isDark)
                val analyzePal = FileCategoryColors.paletteFor(FileCategory.DOCUMENTS, colors.isDark)
                val findPal = FileCategoryColors.paletteFor(FileCategory.CODE, colors.isDark)
                val settingsPal = FileCategoryColors.paletteFor(FileCategory.AUDIO, colors.isDark)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DrawerToolTile(
                        label = "Trash",
                        description = "Trash inspector",
                        modifier = Modifier.weight(1f),
                        badgeColor = trashPal.bg,
                        contentColor = trashPal.text,
                        onClick = { onOpenTrash(); onClose() },
                    ) { DeleteIcon(tint = trashPal.text, size = 18.dp) }
                    DrawerToolTile(
                        label = "Analyze",
                        description = "Analyze storage",
                        enabled = !isSaf,
                        modifier = Modifier.weight(1f),
                        badgeColor = analyzePal.bg,
                        contentColor = analyzePal.text,
                        onClick = { onAnalyze(); onClose() },
                    ) { AnalyzeIcon(tint = analyzePal.text, size = 18.dp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DrawerToolTile(
                        label = "Find",
                        description = "Find in files",
                        enabled = !isSaf,
                        modifier = Modifier.weight(1f),
                        badgeColor = findPal.bg,
                        contentColor = findPal.text,
                        onClick = { onFindInFiles(); onClose() },
                    ) { SearchIcon(tint = findPal.text, size = 18.dp) }
                    DrawerToolTile(
                        label = "Settings",
                        description = "Settings",
                        modifier = Modifier.weight(1f),
                        badgeColor = settingsPal.bg,
                        contentColor = settingsPal.text,
                        onClick = { onOpenSettings(); onClose() },
                    ) { SettingsIcon(tint = settingsPal.text, size = 18.dp) }
                }
            }
            DrawerHairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp),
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
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

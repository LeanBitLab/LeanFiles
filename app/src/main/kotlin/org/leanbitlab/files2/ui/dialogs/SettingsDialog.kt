package org.leanbitlab.files2.ui.dialogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType
import org.leanbitlab.files2.ui.theme.ThemeChoice

private enum class SettingsTab {
    THEME,
    ABOUT,
    WHATS_NEW,
    SUPPORT,
}

private val SettingsCardShape = RoundedCornerShape(16.dp)

@Composable
fun SettingsDialog(
    themeChoice: ThemeChoice,
    onThemeSelect: (ThemeChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    var selectedTab by remember { mutableStateOf(SettingsTab.THEME) }
    BackHandler(onBack = onDismiss)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("SETTINGS", style = PaperInkType.title.copy(color = colors.ink))
            BasicText("LeanFiles · v1.0.0", style = PaperInkType.meta.copy(color = colors.inkMuted))
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            when (selectedTab) {
                SettingsTab.THEME -> ThemeSettingsContent(themeChoice, onThemeSelect)
                SettingsTab.ABOUT -> AboutSettingsContent()
                SettingsTab.WHATS_NEW -> WhatsNewSettingsContent()
                SettingsTab.SUPPORT -> SupportSettingsContent()
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        val tabPal = FileCategoryColors.uiAccentPalette(colors.isDark)
        val activeBg = lerp(tabPal.bg, tabPal.border, if (colors.isDark) 0.28f else 0.24f)
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingsTab.entries.forEach { tab ->
                    val isActive = tab == selectedTab
                    val label = when (tab) {
                        SettingsTab.THEME -> "THEME"
                        SettingsTab.ABOUT -> "ABOUT"
                        SettingsTab.WHATS_NEW -> "WHAT'S NEW"
                        SettingsTab.SUPPORT -> "SUPPORT"
                    }
                    Box(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(PaperInkShapes.button)
                            .background(if (isActive) activeBg else colors.surfaceRaised, PaperInkShapes.button)
                            .clickable { selectedTab = tab }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            label,
                            style = PaperInkType.label.copy(color = if (isActive) tabPal.text else colors.ink),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            IconAction(label = "Close settings", onClick = onDismiss) {
                CloseIcon(tint = it, size = 18.dp)
            }
        }
    }
}

@Composable
private fun ThemeSettingsContent(
    current: ThemeChoice,
    onSelect: (ThemeChoice) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val selPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val selBg = lerp(selPal.bg, selPal.border, if (colors.isDark) 0.28f else 0.20f)
    val options = listOf(
        ThemeChoice.SYSTEM to ("SYSTEM DEFAULT" to "Follow Android system dark mode"),
        ThemeChoice.DARK to ("DARK MODE" to "Monochrome ink on deep black"),
        ThemeChoice.LIGHT to ("LIGHT MODE" to "Monochrome ink on clean white"),
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText("APPEARANCE", style = PaperInkType.label.copy(color = colors.inkMuted))
        options.forEach { (choice, desc) ->
            val isSelected = choice == current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(SettingsCardShape)
                    .background(if (isSelected) selBg else colors.surface)
                    .clickable { onSelect(choice) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(desc.first, style = PaperInkType.bodyStrong.copy(color = if (isSelected) selPal.text else colors.ink))
                    Spacer(modifier = Modifier.height(2.dp))
                    BasicText(
                        desc.second,
                        style = PaperInkType.meta.copy(color = if (isSelected) selPal.text.copy(alpha = 0.75f) else colors.inkMuted),
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutSettingsContent() {
    val colors = LocalPaperInkColors.current
    val pal = FileCategoryColors.paletteFor(FileCategory.CODE, colors.isDark)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SettingsCardShape)
                .background(pal.bg)
                .padding(16.dp),
        ) {
            BasicText("LeanFiles", style = PaperInkType.title.copy(color = pal.text))
            Spacer(modifier = Modifier.height(2.dp))
            BasicText("by LeanBitLab", style = PaperInkType.body.copy(color = pal.text.copy(alpha = 0.8f)))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText("Version 1.0.0", style = PaperInkType.meta.copy(color = pal.text.copy(alpha = 0.72f)))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SettingsCardShape)
                .background(colors.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText("ARCHITECTURE", style = PaperInkType.label.copy(color = colors.inkMuted))
            BasicText(
                "An offline-first, high performance Android file manager engineered for precision, speed, and privacy.",
                style = PaperInkType.body.copy(color = colors.ink),
            )
            BasicText(
                "Native Zig core (v0.17.1) with 16 KB ELF alignment, SQLite WAL metadata, memory-mapped trigram search, and zero network access.",
                style = PaperInkType.meta.copy(color = colors.inkMuted),
            )
        }
    }
}

@Composable
private fun WhatsNewSettingsContent() {
    val colors = LocalPaperInkColors.current
    val dotColor = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.IMAGES, colors.isDark), colors.isDark)
    val highlights = listOf(
        "Home Startup & Bottom Breadcrumbs: Instant categorized Home view and one-handed bottom breadcrumb bar.",
        "Pastel Category Accents: Cohesive soft pastel icons, tabs, selections, and storage breakdown.",
        "Virtual Archive & Trash Tabs: Browse archives and restore deleted entries directly in directory rows.",
        "Built-in Viewers & Tools: Bottom-docked image, video, audio, PDF, text/hex editor, analyzer, and finder.",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SettingsCardShape)
            .background(colors.surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText("RECENT UPDATES", style = PaperInkType.label.copy(color = colors.inkMuted))
        highlights.forEach { text ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .size(6.dp)
                        .background(dotColor, PaperInkShapes.pill),
                )
                Spacer(modifier = Modifier.width(10.dp))
                BasicText(text, style = PaperInkType.body.copy(color = colors.ink))
            }
        }
    }
}

@Composable
private fun SupportSettingsContent() {
    val colors = LocalPaperInkColors.current
    val pal = FileCategoryColors.paletteFor(FileCategory.IMAGES, colors.isDark)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SettingsCardShape)
                .background(pal.bg)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText("SUPPORT & PRIVACY", style = PaperInkType.label.copy(color = pal.text))
            BasicText(
                "100% offline. Zero network permissions, zero analytics, zero crash reporting, zero trackers.",
                style = PaperInkType.body.copy(color = pal.text),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SettingsCardShape)
                .background(colors.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText("LICENSE & SOURCE", style = PaperInkType.label.copy(color = colors.inkMuted))
            BasicText("Open source under the Apache License, Version 2.0.", style = PaperInkType.body.copy(color = colors.ink))
            BasicText("github.com/leanbitlab/leanfiles", style = PaperInkType.meta.copy(color = colors.inkMuted))
        }
    }
}

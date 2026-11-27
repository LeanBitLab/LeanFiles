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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.CheckIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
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
            .background(colors.bg)
            .safeDrawingPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                BasicText("SETTINGS", style = PaperInkType.title.copy(color = colors.ink))
                Spacer(modifier = Modifier.height(2.dp))
                BasicText("LeanFiles · v1.0.0", style = PaperInkType.meta.copy(color = colors.inkMuted))
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(PaperInkShapes.pill)
                    .background(colors.surfaceRaised)
                    .clickable(onClick = onDismiss)
                    .semantics { role = Role.Button; contentDescription = "Close settings" },
                contentAlignment = Alignment.Center,
            ) {
                CloseIcon(tint = colors.ink, size = 18.dp)
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                        .clip(PaperInkShapes.button)
                        .background(if (isActive) colors.inverseBg else colors.surfaceRaised)
                        .clickable { selectedTab = tab }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        label,
                        style = PaperInkType.label.copy(color = if (isActive) colors.inverseInk else colors.ink),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            when (selectedTab) {
                SettingsTab.THEME -> ThemeSettingsContent(themeChoice, onThemeSelect)
                SettingsTab.ABOUT -> AboutSettingsContent()
                SettingsTab.WHATS_NEW -> WhatsNewSettingsContent()
                SettingsTab.SUPPORT -> SupportSettingsContent()
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ThemeSettingsContent(
    current: ThemeChoice,
    onSelect: (ThemeChoice) -> Unit,
) {
    val colors = LocalPaperInkColors.current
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
                    .background(if (isSelected) colors.surfaceRaised else colors.surface)
                    .clickable { onSelect(choice) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(desc.first, style = PaperInkType.bodyStrong.copy(color = colors.ink))
                    Spacer(modifier = Modifier.height(2.dp))
                    BasicText(desc.second, style = PaperInkType.meta.copy(color = colors.inkMuted))
                }
                if (isSelected) {
                    CheckIcon(tint = colors.ink, size = 18.dp)
                }
            }
        }
    }
}

@Composable
private fun AboutSettingsContent() {
    val colors = LocalPaperInkColors.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SettingsCardShape)
                .background(colors.surface)
                .padding(16.dp),
        ) {
            BasicText("LeanFiles", style = PaperInkType.title.copy(color = colors.ink))
            Spacer(modifier = Modifier.height(2.dp))
            BasicText("by LeanBitLab", style = PaperInkType.body.copy(color = colors.inkMuted))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText("Version 1.0.0", style = PaperInkType.meta.copy(color = colors.inkMuted))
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
                "Native Zig core (v0.14.1) with 16 KB ELF alignment, SQLite WAL metadata, memory-mapped trigram search, and zero network access.",
                style = PaperInkType.meta.copy(color = colors.inkMuted),
            )
        }
    }
}

@Composable
private fun WhatsNewSettingsContent() {
    val colors = LocalPaperInkColors.current
    val highlights = listOf(
        "Virtual Archive Tabs: Explore zip files with first-class folder navigation and compact tab labels.",
        "Virtual Trash Bin: View, restore, and permanently purge deleted files directly through full directory rows.",
        "Tonal Monochrome Redesign: Paper & Ink surfaces with seamless dropdowns and unified bottom bars.",
        "Built-in Viewers: Lightweight image, video, and paged text/hex viewers with grounded bottom controls.",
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
            Row(modifier = Modifier.fillMaxWidth()) {
                BasicText("•", style = PaperInkType.bodyStrong.copy(color = colors.ink))
                Spacer(modifier = Modifier.width(8.dp))
                BasicText(text, style = PaperInkType.body.copy(color = colors.ink))
            }
        }
    }
}

@Composable
private fun SupportSettingsContent() {
    val colors = LocalPaperInkColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SettingsCardShape)
            .background(colors.surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText("SUPPORT & PRIVACY", style = PaperInkType.label.copy(color = colors.inkMuted))
        BasicText(
            "Privacy: 100% offline. Zero network permissions, zero analytics, zero crash reporting, zero trackers.",
            style = PaperInkType.body.copy(color = colors.ink),
        )
        BasicText(
            "License: Open source under the Apache License, Version 2.0.",
            style = PaperInkType.body.copy(color = colors.ink),
        )
        BasicText(
            "Repository: github.com/leanbitlab/leanfiles",
            style = PaperInkType.meta.copy(color = colors.inkMuted),
        )
    }
}

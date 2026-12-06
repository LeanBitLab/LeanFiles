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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.BrightnessIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.InfoIcon
import org.leanbitlab.files2.ui.icons.PlusIcon
import org.leanbitlab.files2.ui.icons.SettingsIcon
import org.leanbitlab.files2.ui.icons.ShareIcon
import org.leanbitlab.files2.ui.screen.FloatingBar
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType
import org.leanbitlab.files2.ui.theme.ThemeChoice

private enum class SettingsTab {
    THEME,
    GENERAL,
    ABOUT,
    WHATS_NEW,
    SUPPORT,
}

@Composable
fun SettingsDialog(
    themeChoice: ThemeChoice,
    onThemeSelect: (ThemeChoice) -> Unit,
    onDismiss: () -> Unit,
    generalSettings: GeneralSettingsState = GeneralSettingsState(),
    onSelectViewMode: (ViewMode) -> Unit = {},
    onSelectSortField: (Int) -> Unit = {},
    onToggleShowHidden: () -> Unit = {},
    onToggleDirsFirst: () -> Unit = {},
    onClearThumbnailCache: () -> Unit = {},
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
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("SETTINGS", style = PaperInkType.title.copy(color = colors.ink))
            BasicText("LeanFiles · v1.0.0", style = PaperInkType.meta.copy(color = colors.inkMuted))
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                when (selectedTab) {
                    SettingsTab.THEME -> ThemeSettingsContent(themeChoice, onThemeSelect)
                    SettingsTab.GENERAL -> GeneralSettingsContent(
                        state = generalSettings,
                        onSelectViewMode = onSelectViewMode,
                        onSelectSortField = onSelectSortField,
                        onToggleShowHidden = onToggleShowHidden,
                        onToggleDirsFirst = onToggleDirsFirst,
                        onClearThumbnailCache = onClearThumbnailCache,
                    )
                    SettingsTab.ABOUT -> AboutSettingsContent()
                    SettingsTab.WHATS_NEW -> WhatsNewSettingsContent()
                    SettingsTab.SUPPORT -> SupportSettingsContent()
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        val tabPal = FileCategoryColors.uiAccentPalette(colors.isDark)
        val activeBg = lerp(tabPal.bg, tabPal.border, if (colors.isDark) 0.36f else 0.24f)
        FloatingBar(horizontalArrangement = Arrangement.SpaceBetween) {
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
                        SettingsTab.GENERAL -> "GENERAL"
                        SettingsTab.ABOUT -> "ABOUT"
                        SettingsTab.WHATS_NEW -> "WHAT'S NEW"
                        SettingsTab.SUPPORT -> "SUPPORT"
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(PaperInkShapes.chip)
                            .background(if (isActive) activeBg else colors.surfaceRaised, PaperInkShapes.chip)
                            .clickable(role = Role.Button) { selectedTab = tab }
                            .semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        val tint = if (isActive) tabPal.text else colors.ink
                        when (tab) {
                            SettingsTab.THEME -> BrightnessIcon(tint = tint, size = 18.dp)
                            SettingsTab.GENERAL -> SettingsIcon(tint = tint, size = 18.dp)
                            SettingsTab.ABOUT -> InfoIcon(tint = tint, iconSize = 18.dp)
                            SettingsTab.WHATS_NEW -> PlusIcon(tint = tint, size = 18.dp)
                            SettingsTab.SUPPORT -> ShareIcon(tint = tint, size = 18.dp)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            IconAction(
                label = "Close settings",
                contentColor = FileCategoryColors.closeStroke(colors.isDark),
                onClick = onDismiss,
            ) {
                CloseIcon(tint = it, size = 18.dp)
            }
        }
    }
}

package org.leanbitlab.files2.ui.dialogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.screen.FloatingBar
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.state.TrashRetention
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType
import org.leanbitlab.files2.ui.theme.ThemeChoice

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
    onSelectTrashRetention: (TrashRetention) -> Unit = {},
) {
    val colors = LocalPaperInkColors.current
    var section by remember { mutableStateOf<SettingsTab?>(null) }
    BackHandler { if (section != null) section = null else onDismiss() }
    val summaries = mapOf(
        SettingsTab.THEME to when (themeChoice) {
            ThemeChoice.SYSTEM -> "SYSTEM"
            ThemeChoice.DARK -> "DARK"
            ThemeChoice.LIGHT -> "LIGHT"
        },
        SettingsTab.GENERAL to generalSettings.viewMode.name,
        SettingsTab.ABOUT to "Version ${appVersionName(LocalContext.current)}",
        SettingsTab.WHATS_NEW to "RECENT UPDATES",
        SettingsTab.SUPPORT to "SUPPORT & PRIVACY",
    )

    Column(modifier = Modifier.fillMaxSize().background(colors.bg)) {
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
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Column(Modifier.padding(start = 8.dp, top = 28.dp, bottom = 22.dp)) {
                    BasicText(section?.label ?: "SETTINGS", style = PaperInkType.display.copy(color = colors.ink))
                    if (section == null) {
                        BasicText("LeanFiles · v${appVersionName(LocalContext.current)}", style = PaperInkType.meta.copy(color = colors.inkMuted))
                    }
                }
                when (section) {
                    null -> SettingsList(summaries) { section = it }
                    SettingsTab.THEME -> ThemeSettingsContent(themeChoice, onThemeSelect)
                    SettingsTab.GENERAL -> GeneralSettingsContent(
                        state = generalSettings,
                        onSelectViewMode = onSelectViewMode,
                        onSelectSortField = onSelectSortField,
                        onToggleShowHidden = onToggleShowHidden,
                        onToggleDirsFirst = onToggleDirsFirst,
                        onClearThumbnailCache = onClearThumbnailCache,
                        onSelectTrashRetention = onSelectTrashRetention,
                    )
                    SettingsTab.ABOUT -> AboutSettingsContent()
                    SettingsTab.WHATS_NEW -> WhatsNewSettingsContent()
                    SettingsTab.SUPPORT -> SupportSettingsContent()
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        // Back and close sit at the two ends, spaced like the other bottom bars.
        FloatingBar(horizontalArrangement = if (section == null) Arrangement.Center else Arrangement.SpaceBetween) {
            if (section != null) {
                IconAction(label = "Back to settings", onClick = { section = null }) {
                    ChevronLeftIcon(tint = it, iconSize = 18.dp)
                }
            }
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

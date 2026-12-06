package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.EyeIcon
import org.leanbitlab.files2.ui.icons.FolderIcon
import org.leanbitlab.files2.ui.icons.RetryIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.icons.WarningIcon
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun ErrorPanel(message: String, onRetry: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopStart) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WarningIcon(tint = colors.ink, size = 20.dp)
                Spacer(modifier = Modifier.width(8.dp))
                BasicText("DIRECTORY READ FAILED", style = PaperInkType.label.copy(color = colors.ink))
            }
            Spacer(modifier = Modifier.height(6.dp))
            BasicText(message, style = PaperInkType.meta.copy(color = colors.inkMuted))
            Spacer(modifier = Modifier.height(10.dp))
            InkButton(label = "RETRY", filled = true, icon = { RetryIcon(tint = it) }, onClick = onRetry)
        }
    }
}

@Composable
fun EmptyPanel(
    showHidden: Boolean,
    onShowHidden: () -> Unit,
    isSearchActive: Boolean = false,
    searchQuery: String = "",
    onClearSearch: () -> Unit = {},
) {
    val colors = LocalPaperInkColors.current
    val searching = isSearchActive && searchQuery.isNotEmpty()
    val folderPal = FileCategoryColors.folderPalette(colors.isDark)

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(PaperInkShapes.button)
                .background(if (searching) colors.surfaceRaised else folderPal.bg),
            contentAlignment = Alignment.Center,
        ) {
            if (searching) {
                SearchIcon(tint = colors.inkMuted, size = 24.dp)
            } else {
                FolderIcon(tint = folderPal.border, fill = folderPal.bg, size = 28.dp)
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        BasicText(
            text = if (searching) "NO MATCHING FILES" else "EMPTY DIRECTORY",
            style = PaperInkType.label.copy(color = colors.ink),
        )
        Spacer(modifier = Modifier.height(4.dp))
        BasicText(
            text = if (searching) "No entries match \"$searchQuery\"" else "This folder has no visible items",
            style = PaperInkType.meta.copy(color = colors.inkMuted, textAlign = TextAlign.Center),
        )
        if (searching) {
            Spacer(modifier = Modifier.height(14.dp))
            InkButton(label = "CLEAR SEARCH", filled = false, icon = { CloseIcon(tint = it) }, onClick = onClearSearch)
        } else if (!showHidden) {
            Spacer(modifier = Modifier.height(14.dp))
            InkButton(label = "SHOW HIDDEN FILES", filled = false, icon = { EyeIcon(tint = it, visible = true) }, onClick = onShowHidden)
        }
    }
}

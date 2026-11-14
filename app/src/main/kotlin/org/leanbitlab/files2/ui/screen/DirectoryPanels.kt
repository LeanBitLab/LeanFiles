package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.WarningIcon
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
                .border(1.dp, colors.ink, PaperInkShapes.dialog)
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
            InkButton(label = "RETRY", filled = true, onClick = onRetry)
        }
    }
}

@Composable
fun EmptyPanel(showHidden: Boolean, onShowHidden: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        BasicText("EMPTY DIRECTORY", style = PaperInkType.label.copy(color = colors.inkMuted))
        if (!showHidden) {
            Spacer(modifier = Modifier.height(10.dp))
            InkButton(label = "SHOW HIDDEN FILES", filled = false, onClick = onShowHidden)
        }
    }
}

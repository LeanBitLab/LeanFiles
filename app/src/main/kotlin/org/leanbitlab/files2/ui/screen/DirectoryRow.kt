package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.CheckIcon
import org.leanbitlab.files2.ui.icons.FileSheetIcon
import org.leanbitlab.files2.ui.icons.FolderIcon
import org.leanbitlab.files2.ui.state.DecodedRow
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DirectoryRow(
    item: DecodedRow,
    permRev: Long,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colors = LocalPaperInkColors.current
    val rowBg = if (isSelected) colors.inverseBg else colors.bg
    val textTint = if (isSelected) colors.inverseInk else colors.ink
    val metaTint = if (isSelected) colors.inverseInk.copy(alpha = 0.7f) else colors.inkMuted

    Column(modifier = Modifier.fillMaxWidth().background(rowBg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .alpha(if (item.isHidden && !isSelected) 0.65f else 1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSelected) CheckIcon(tint = textTint, size = 22.dp)
            else if (item.isDir) FolderIcon(tint = textTint, size = 24.dp)
            else FileSheetIcon(tint = metaTint, extTag = item.extTag, size = 24.dp)

            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    item.name,
                    style = (if (item.isDir) PaperInkType.bodyStrong else PaperInkType.body).copy(color = textTint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BasicText(
                    item.meta,
                    style = PaperInkType.meta.copy(color = metaTint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.isSymlink) {
                Spacer(modifier = Modifier.width(8.dp))
                BasicText(
                    "LINK",
                    style = PaperInkType.label.copy(color = metaTint),
                    modifier = Modifier
                        .border(1.dp, if (isSelected) colors.inverseInk else colors.hairline, PaperInkShapes.chip)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(if (isSelected) colors.hairline.copy(alpha = 0.2f) else colors.hairline)
        )
    }
}

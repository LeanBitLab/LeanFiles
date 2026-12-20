package org.leanbitlab.files2.ui.dialogs

import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.FolderIcon
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkElevation
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType
import java.io.File

@Composable
fun DestinationFolderMenu(
    archivePath: String,
    onSelectBaseDir: (String) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val storageRoot = runCatching { Environment.getExternalStorageDirectory()?.absolutePath }.getOrNull() ?: "/storage/emulated/0"
    val parentDir = File(archivePath).parent ?: storageRoot

    val destinations = listOf(
        "Current Folder" to parentDir,
        "Downloads" to "$storageRoot/Download",
        "Documents" to "$storageRoot/Documents",
        "DCIM" to "$storageRoot/DCIM",
        "Pictures" to "$storageRoot/Pictures",
        "Music" to "$storageRoot/Music",
    )

    Column(
        modifier = Modifier
            .width(240.dp)
            .shadow(PaperInkElevation.overlay, PaperInkShapes.dialog)
            .background(colors.surfaceRaised, PaperInkShapes.dialog)
            .padding(vertical = 6.dp),
    ) {
        BasicText(
            text = "EXTRACT TO FOLDER",
            style = PaperInkType.label.copy(color = colors.inkMuted),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        destinations.forEach { (label, path) ->
            FolderMenuRow(
                label = label,
                path = path,
                onClick = { onSelectBaseDir(path) },
            )
        }
    }
}

@Composable
internal fun FolderMenuRow(
    label: String,
    path: String,
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FolderIcon(tint = colors.ink, size = 18.dp)
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = label,
                style = PaperInkType.label.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = path,
                style = PaperInkType.meta.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

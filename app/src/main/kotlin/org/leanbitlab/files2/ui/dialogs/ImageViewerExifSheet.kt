package org.leanbitlab.files2.ui.dialogs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.ExifSummary
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun ImageViewerExifSheet(
    exif: ExifSummary?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, colors.hairline, PaperInkShapes.dialog)
            .background(colors.surfaceRaised, PaperInkShapes.dialog)
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "EXIF METADATA",
                style = PaperInkType.label.copy(color = colors.ink),
            )
            Box(
                modifier = Modifier
                    .border(1.dp, colors.hairline, PaperInkShapes.button)
                    .background(colors.surface, PaperInkShapes.button)
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                BasicText(
                    text = "CLOSE",
                    style = PaperInkType.label.copy(color = colors.inkMuted),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (exif == null) {
            BasicText(
                text = "NO EXIF METADATA FOUND",
                style = PaperInkType.meta.copy(color = colors.inkMuted),
            )
        } else {
            exif.cameraModel?.let { ExifRow("CAMERA", it, context) }
            exif.dimensions?.let { ExifRow("DIMENSIONS", it, context) }
            exif.dateTime?.let { ExifRow("DATE TAKEN", it, context) }

            val exposureDetails = buildList {
                exif.exposureTime?.let { add(it) }
                exif.fNumber?.let { add(it) }
                exif.iso?.let { add("ISO $it") }
            }.joinToString("   ")

            if (exposureDetails.isNotEmpty()) {
                ExifRow("EXPOSURE", exposureDetails, context)
            }
            exif.focalLength?.let { ExifRow("FOCAL LENGTH", it, context) }
            exif.gpsCoordinates?.let { ExifRow("GPS", it, context) }
        }
    }
}

@Composable
private fun ExifRow(label: String, value: String, context: Context) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText(label, value))
            }
            .padding(vertical = 4.dp)
            .semantics { role = Role.Button },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = PaperInkType.meta.copy(color = colors.inkMuted),
            modifier = Modifier.width(110.dp),
        )
        BasicText(
            text = value,
            style = PaperInkType.body.copy(color = colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

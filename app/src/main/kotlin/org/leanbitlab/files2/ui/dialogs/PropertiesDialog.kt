package org.leanbitlab.files2.ui.dialogs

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.ExifSummary
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.state.PropertiesUiState
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PropertiesDialog(
    state: PropertiesUiState,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val clipboard = LocalClipboardManager.current
    var copiedLabel by remember { mutableStateOf<String?>(null) }

    fun copyToClipboard(label: String, text: String) {
        clipboard.setText(AnnotatedString(text))
        copiedLabel = label
    }

    PaperInkModal(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.ink, PaperInkShapes.dialog)
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "PROPERTIES",
                    style = PaperInkType.label.copy(color = colors.ink),
                )
                if (copiedLabel != null) {
                    BasicText(
                        text = "COPIED $copiedLabel",
                        style = PaperInkType.meta.copy(color = colors.inkMuted),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText("LOADING...", style = PaperInkType.meta.copy(color = colors.inkMuted))
                    }
                }
                state.errorMessage != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(state.errorMessage, style = PaperInkType.body.copy(color = colors.ink))
                    }
                }
                state.properties != null -> {
                    val props = state.properties
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        PropertyRow(
                            label = "NAME",
                            value = props.displayName,
                            onClick = { copyToClipboard("NAME", props.displayName) },
                        )
                        PropertyRow(
                            label = "PATH",
                            value = props.path,
                            onClick = { copyToClipboard("PATH", props.path) },
                        )
                        PropertyRow(
                            label = "TYPE",
                            value = if (props.isDir) "Directory (${props.mimeType})" else props.mimeType,
                        )

                        if (!props.isDir) {
                            val sizeStr = if (props.allocatedBytes > 0 && props.allocatedBytes != props.sizeBytes) {
                                "${TransferFormatters.formatBytes(props.sizeBytes)} (${TransferFormatters.formatBytes(props.allocatedBytes)} on disk)"
                            } else {
                                TransferFormatters.formatBytes(props.sizeBytes)
                            }
                            PropertyRow(
                                label = "SIZE",
                                value = "$sizeStr (${props.sizeBytes} B)",
                                onClick = { copyToClipboard("SIZE", props.sizeBytes.toString()) },
                            )
                        } else {
                            val dirText = when {
                                state.isDirStatsLoading -> "Calculating..."
                                state.dirStats != null -> {
                                    val ds = state.dirStats
                                    "${TransferFormatters.formatBytes(ds.totalBytes)} (${ds.fileCount} files, ${ds.dirCount} folders)"
                                }
                                else -> "Directory"
                            }
                            PropertyRow(label = "CONTENT", value = dirText)
                        }

                        PropertyRow(
                            label = "MODIFIED",
                            value = formatTime(props.mtimeSec),
                        )

                        PropertyRow(
                            label = "PERMISSIONS",
                            value = props.modeOctal,
                        )

                        if (!props.isSaf && props.uid >= 0) {
                            PropertyRow(
                                label = "OWNER",
                                value = "UID: ${props.uid} / GID: ${props.gid}",
                            )
                        }

                        if (props.isSymlink && props.symlinkTarget.isNotEmpty()) {
                            PropertyRow(
                                label = "TARGET",
                                value = props.symlinkTarget,
                                onClick = { copyToClipboard("TARGET", props.symlinkTarget) },
                            )
                        }

                        if (!props.isDir && !props.isSaf) {
                            val hashText = when {
                                state.isHashLoading -> "Calculating (Blake3)..."
                                state.hash != null -> state.hash
                                else -> "Not calculated"
                            }
                            PropertyRow(
                                label = "CHECKSUM",
                                value = hashText,
                                onClick = if (state.hash != null) {
                                    { copyToClipboard("CHECKSUM", state.hash) }
                                } else null,
                            )
                        }

                        if (state.exif != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(colors.hairline),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            BasicText(
                                text = "EXIF METADATA",
                                style = PaperInkType.label.copy(color = colors.ink),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            ExifSection(state.exif)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .background(colors.inverseBg, PaperInkShapes.button)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "CLOSE",
                        style = PaperInkType.label.copy(color = colors.inverseInk),
                    )
                }
            }
        }
    }
}

@Composable
private fun PropertyRow(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalPaperInkColors.current
    val rowModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
    }

    Column(modifier = rowModifier) {
        BasicText(
            text = label,
            style = PaperInkType.meta.copy(color = colors.inkMuted),
        )
        Spacer(modifier = Modifier.height(2.dp))
        BasicText(
            text = value,
            style = PaperInkType.body.copy(color = colors.ink),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ExifSection(exif: ExifSummary) {
    if (exif.cameraModel != null) {
        PropertyRow(label = "CAMERA", value = exif.cameraModel)
    }
    if (exif.dimensions != null) {
        PropertyRow(label = "DIMENSIONS", value = exif.dimensions)
    }
    if (exif.dateTime != null) {
        PropertyRow(label = "DATE TAKEN", value = exif.dateTime)
    }
    val exposureDetails = buildList {
        exif.exposureTime?.let { add(it) }
        exif.fNumber?.let { add(it) }
        exif.iso?.let { add(it) }
    }.joinToString("  ")
    if (exposureDetails.isNotEmpty()) {
        PropertyRow(label = "EXPOSURE", value = exposureDetails)
    }
    if (exif.focalLength != null) {
        PropertyRow(label = "FOCAL LENGTH", value = exif.focalLength)
    }
    if (exif.gpsCoordinates != null) {
        PropertyRow(label = "GPS", value = exif.gpsCoordinates)
    }
}

private fun formatTime(sec: Long): String {
    if (sec <= 0L) return "N/A"
    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    return sdf.format(Date(sec * 1000L))
}

package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.ui.icons.CheckIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.DeleteIcon
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkDisabledAlpha
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val CLOSE_LABELS = setOf("CANCEL", "CLOSE")
private val CONFIRM_LABELS = setOf("CREATE", "RENAME", "UNLOCK", "EXTRACT", "APPLY")

/** The one dialog action button: an icon for close, confirm and delete, text for anything else. */
@Composable
internal fun DialogIconButton(
    label: String,
    filled: Boolean,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val pal = when {
        destructive -> FileCategoryColors.paletteFor(FileCategory.VIDEO, colors.isDark)
        filled -> FileCategoryColors.uiAccentPalette(colors.isDark)
        else -> null
    }
    val bg = pal?.bg ?: colors.surfaceRaised
    val fg: Color = pal?.text ?: colors.ink
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .widthIn(min = 56.dp)
            .alpha(if (enabled) 1f else PaperInkDisabledAlpha)
            .background(bg, PaperInkShapes.button)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp)
            .semantics {
                role = Role.Button
                contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            label in CLOSE_LABELS -> CloseIcon(tint = fg, size = 18.dp)
            destructive -> DeleteIcon(tint = fg, size = 20.dp)
            label in CONFIRM_LABELS -> CheckIcon(tint = fg, size = 20.dp)
            else -> BasicText(text = label, style = PaperInkType.label.copy(color = fg))
        }
    }
}

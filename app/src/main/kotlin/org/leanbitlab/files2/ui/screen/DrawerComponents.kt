package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.ui.icons.CheckIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkDisabledAlpha
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val DrawerCardShape = PaperInkShapes.button

@Composable
internal fun DrawerHairlineDivider() {
    val colors = LocalPaperInkColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .height(1.dp)
            .background(colors.hairline),
    )
}

@Composable
internal fun DrawerSectionHeader(title: String) {
    val colors = LocalPaperInkColors.current
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        BasicText(title, style = PaperInkType.label.copy(color = colors.inkMuted))
    }
}

@Composable
internal fun DrawerToolTile(
    label: String,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    badgeColor: Color? = null,
    contentColor: Color? = null,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(DrawerCardShape)
            .alpha(if (enabled) 1f else PaperInkDisabledAlpha)
            .background(badgeColor ?: colors.surfaceRaised)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = description
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(modifier = Modifier.width(8.dp))
        BasicText(
            text = label,
            style = PaperInkType.bodyStrong.copy(color = contentColor ?: colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun DrawerItemRow(
    label: String,
    subtext: String? = null,
    isSelected: Boolean,
    enabled: Boolean = true,
    badgeColor: Color? = null,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit = {},
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val rowMod = if (isSelected) Modifier.background(colors.surfaceRaised, DrawerCardShape) else Modifier
    val labelColor = if (enabled) colors.ink else colors.inkFaint
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .heightIn(min = 48.dp)
            .clip(DrawerCardShape)
            .then(rowMod)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (badgeColor != null) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(PaperInkShapes.chip)
                    .background(badgeColor),
                contentAlignment = Alignment.Center,
            ) {
                leading()
            }
        } else {
            leading()
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                label,
                style = (if (isSelected) PaperInkType.bodyStrong else PaperInkType.body).copy(color = labelColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtext != null) {
                BasicText(subtext, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
    }
}

/** Cross that turns into a tick on the first tap; the tick removes. It turns back by itself. */
@Composable
internal fun RemoveBookmarkButton(name: String, asking: Boolean, onAsk: (Boolean) -> Unit, onRemove: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val red = FileCategoryColors.paletteFor(FileCategory.VIDEO, colors.isDark)
    val a11y = LocalAccessibilityManager.current
    if (asking) {
        LaunchedEffect(Unit) {
            delay(a11y?.calculateRecommendedTimeoutMillis(CONFIRM_MS, containsIcons = true, containsControls = true) ?: CONFIRM_MS)
            onAsk(false)
        }
    }
    IconAction(
        label = if (asking) "Confirm: remove bookmark $name" else "Remove bookmark $name",
        buttonSize = 32.dp,
        containerColor = if (asking) red.bg else null,
        contentColor = if (asking) red.text else colors.inkMuted,
        onClick = { if (asking) onRemove() else onAsk(true) },
    ) { if (asking) CheckIcon(tint = it, size = 18.dp) else CloseIcon(tint = it, size = 14.dp) }
}

private const val CONFIRM_MS = 3_000L

@Composable
internal fun DrawerTabRow(
    tab: TabItem,
    isActive: Boolean,
    canClose: Boolean,
    onClick: () -> Unit,
    onCloseTab: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val rowMod = if (isActive) Modifier.background(colors.surfaceRaised, DrawerCardShape) else Modifier
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .heightIn(min = 44.dp)
            .clip(DrawerCardShape)
            .then(rowMod)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                tab.displayName,
                style = (if (isActive) PaperInkType.bodyStrong else PaperInkType.body).copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (canClose) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(PaperInkShapes.pill)
                    .background(colors.surfaceSubtle)
                    .clickable(onClick = onCloseTab)
                    .semantics { contentDescription = "Close tab" },
                contentAlignment = Alignment.Center,
            ) {
                CloseIcon(tint = FileCategoryColors.closeStroke(colors.isDark), size = 14.dp)
            }
        }
    }
}

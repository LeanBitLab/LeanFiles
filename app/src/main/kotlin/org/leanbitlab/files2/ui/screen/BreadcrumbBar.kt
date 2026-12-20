package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.PathCrumb
import org.leanbitlab.files2.ui.theme.barDp
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun BreadcrumbBar(
    state: DirUiState,
    onNavigatePath: (String) -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    val modeLabel = when (state.storageMode) {
        StorageMode.ALL_FILES -> "ALL FILES"
        StorageMode.SAF_TREE -> "SAF TREE"
        StorageMode.APP_SCOPED -> "APP SCOPED"
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .heightIn(min = barDp(40.dp, 32.dp))
            .clip(PaperInkShapes.button)
            .background(colors.surface)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BreadcrumbTrail(
            crumbs = state.breadcrumbs,
            fallbackPath = state.currentPathDisplay,
            onNavigatePath = onNavigatePath,
            onNavigateUp = onNavigateUp,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        BasicText(
            "${state.snapshot?.count ?: 0} items",
            style = PaperInkType.meta.copy(color = colors.inkMuted),
            maxLines = 1,
        )
        if (state.storageMode != StorageMode.ALL_FILES) {
            Spacer(modifier = Modifier.width(6.dp))
            BasicText(
                modeLabel,
                style = PaperInkType.label.copy(color = colors.inkMuted),
                modifier = Modifier
                    .background(colors.surfaceRaised, PaperInkShapes.chip)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
internal fun BreadcrumbTrail(
    crumbs: List<PathCrumb>,
    fallbackPath: String,
    onNavigatePath: (String) -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    val scroll = rememberScrollState()
    LaunchedEffect(crumbs) {
        scroll.animateScrollTo(scroll.maxValue)
    }

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (crumbs.size > 1) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(PaperInkShapes.chip)
                    .background(colors.surfaceRaised)
                    .clickable(role = Role.Button, onClickLabel = "Up one folder", onClick = onNavigateUp)
                    .semantics { contentDescription = "Up one folder" },
                contentAlignment = Alignment.Center,
            ) {
                ChevronLeftIcon(tint = colors.ink, iconSize = 15.dp)
            }
            Spacer(modifier = Modifier.width(6.dp))
        }
        if (crumbs.isEmpty()) {
            BasicText(
                fallbackPath,
                style = PaperInkType.meta.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Row(
                modifier = Modifier.horizontalScroll(scroll),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                crumbs.forEachIndexed { idx, crumb ->
                    val isLast = idx == crumbs.lastIndex
                    BasicText(
                        text = crumb.label,
                        style = PaperInkType.meta.copy(
                            color = if (isLast) colors.ink else colors.inkMuted,
                            fontWeight = if (isLast) FontWeight.Medium else FontWeight.Normal,
                        ),
                        maxLines = 1,
                        modifier = Modifier
                            .clip(PaperInkShapes.chip)
                            .clickable(enabled = !isLast, role = Role.Button) {
                                onNavigatePath(crumb.pathBytes.decodeToString())
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                    if (!isLast) {
                        BasicText(
                            text = "/",
                            style = PaperInkType.meta.copy(color = colors.inkFaint),
                            modifier = Modifier.padding(horizontal = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

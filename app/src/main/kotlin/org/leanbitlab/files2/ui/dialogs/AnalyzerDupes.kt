package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.DupeFunnel
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.ui.icons.DupesIcon
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.state.AnalyzerState
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkDisabledAlpha
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val STAGES = listOf("SAME SIZE", "SAME FIRST 4 KB", "SAME LAST 4 KB", "SAME SHA-256")
private val DupeCardShape = PaperInkShapes.bar

@Composable
fun AnalyzerDupes(state: AnalyzerState, onFind: () -> Unit, onReveal: (String) -> Unit) {
    val dupes = state.dupes
    when {
        state.dupesRunning -> AnalyzerNote("CHECKING · ${STAGES[state.dupeStage.coerceIn(0, 3)]}")
        dupes == null -> StartPane(state.result?.sizeGroups?.values?.sumOf { it.size } ?: 0, onFind)
        else -> DupeList(dupes, onReveal)
    }
}

@Composable
private fun StartPane(candidates: Int, onFind: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Box(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(DupeCardShape)
                .background(colors.surface)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText("DUPLICATE SCAN", style = PaperInkType.title.copy(color = colors.ink))
            Spacer(Modifier.height(6.dp))
            BasicText(
                "$candidates FILES SHARE A SIZE (64 KB AND UP)",
                style = PaperInkType.meta.copy(color = colors.inkMuted),
            )
            Spacer(Modifier.height(16.dp))
            val btnPal = FileCategoryColors.uiAccentPalette(colors.isDark)
            Box(
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .clip(PaperInkShapes.button)
                    .alpha(if (candidates > 1) 1f else PaperInkDisabledAlpha)
                    .background(btnPal.bg, PaperInkShapes.button)
                    .clickable(enabled = candidates > 1, role = Role.Button, onClick = onFind)
                    .padding(horizontal = 24.dp)
                    .semantics { contentDescription = "FIND DUPLICATES" },
                contentAlignment = Alignment.Center,
            ) {
                DupesIcon(tint = btnPal.text, size = 22.dp)
            }
        }
    }
}

@Composable
private fun DupeList(funnel: DupeFunnel, onReveal: (String) -> Unit) {
    val colors = LocalPaperInkColors.current
    val counts = listOf(funnel.sameSize, funnel.sameHead, funnel.sameTail, funnel.sameHash)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        item(key = "funnel") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(DupeCardShape)
                    .background(colors.surface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                STAGES.forEachIndexed { i, label ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        BasicText(label, Modifier.weight(1f), style = PaperInkType.meta.copy(color = colors.inkMuted))
                        BasicText("${counts[i]}", style = PaperInkType.meta.copy(color = colors.ink))
                    }
                }
                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(colors.hairline))
                BasicText(
                    "RECLAIMABLE ${TransferFormatters.formatBytes(funnel.reclaimable)} · ${funnel.groups.size} GROUPS",
                    style = PaperInkType.label.copy(color = colors.ink),
                )
            }
        }
        if (funnel.groups.isEmpty()) item(key = "none") { AnalyzerNote("NO DUPLICATES") }
        funnel.groups.forEachIndexed { g, group ->
            item(key = "h$g") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                ) {
                    BasicText(
                        "${group.paths.size} × ${TransferFormatters.formatBytes(group.bytes)}",
                        modifier = Modifier
                            .clip(PaperInkShapes.chip)
                            .background(colors.surfaceRaised)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        style = PaperInkType.label.copy(color = colors.ink),
                    )
                }
            }
            items(group.paths, key = { "g$g:$it" }) { p ->
                AnalyzerRow(
                    title = p.substringAfterLast('/'),
                    subtitle = p.substringBeforeLast('/'),
                    trailing = "",
                    onClick = { onReveal(p) },
                )
            }
        }
    }
}

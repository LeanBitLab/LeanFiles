package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.DupeFunnel
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.state.AnalyzerState
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val STAGES = listOf("SAME SIZE", "SAME FIRST 4 KB", "SAME LAST 4 KB", "SAME SHA-256")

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
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            "$candidates FILES SHARE A SIZE (64 KB AND UP)",
            style = PaperInkType.meta.copy(color = colors.inkMuted),
        )
        Box(
            modifier = Modifier
                .padding(top = 16.dp)
                .heightIn(min = 40.dp)
                .background(colors.inverseBg, PaperInkShapes.button)
                .clickable(enabled = candidates > 1, role = Role.Button, onClick = onFind)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText("FIND DUPLICATES", style = PaperInkType.label.copy(color = colors.inverseInk))
        }
    }
}

@Composable
private fun DupeList(funnel: DupeFunnel, onReveal: (String) -> Unit) {
    val colors = LocalPaperInkColors.current
    val counts = listOf(funnel.sameSize, funnel.sameHead, funnel.sameTail, funnel.sameHash)
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "funnel") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .background(colors.surfaceRaised, PaperInkShapes.button)
                    .padding(12.dp),
            ) {
                STAGES.forEachIndexed { i, label ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        BasicText(label, Modifier.weight(1f), style = PaperInkType.meta.copy(color = colors.inkMuted))
                        BasicText("${counts[i]}", style = PaperInkType.meta.copy(color = colors.ink))
                    }
                }
                BasicText(
                    "RECLAIMABLE ${TransferFormatters.formatBytes(funnel.reclaimable)} · ${funnel.groups.size} GROUPS",
                    Modifier.padding(top = 8.dp),
                    style = PaperInkType.label.copy(color = colors.ink),
                )
            }
        }
        if (funnel.groups.isEmpty()) item(key = "none") { AnalyzerNote("NO DUPLICATES") }
        funnel.groups.forEachIndexed { g, group ->
            item(key = "h$g") {
                BasicText(
                    "${group.paths.size} × ${TransferFormatters.formatBytes(group.bytes)}",
                    Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                    style = PaperInkType.label.copy(color = colors.inkMuted),
                )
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

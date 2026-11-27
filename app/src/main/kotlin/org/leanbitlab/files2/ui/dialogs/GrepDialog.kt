package org.leanbitlab.files2.ui.dialogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.repo.GrepHit
import org.leanbitlab.files2.data.repo.GrepScope
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.state.GrepController
import org.leanbitlab.files2.ui.state.GrepState
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val InputBoxShape = RoundedCornerShape(12.dp)

/** Full-screen content search. [onOpenHit] opens the text viewer at the hit's line. */
@Composable
fun GrepDialog(
    state: GrepState,
    controller: GrepController,
    onOpenHit: (GrepHit) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    BackHandler { if (state.running) controller.stop() else onDismiss() }
    Column(Modifier.fillMaxSize().background(colors.bg).safeDrawingPadding()) {
        GrepTopBar(state, onDismiss)
        GrepQueryRow(state, controller)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AnalyzerChip("REGEX", on = state.regex, onClick = controller::toggleRegex)
            AnalyzerChip("MATCH CASE", on = state.matchCase, onClick = controller::toggleCase)
            GrepScope.entries.forEach { s -> AnalyzerChip(s.label, on = state.scope == s) { controller.setScope(s) } }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val error = state.error
            when {
                error != null -> AnalyzerNote(error)
                state.hits.isEmpty() && state.running -> AnalyzerNote("SEARCHING")
                state.hits.isEmpty() && state.done -> AnalyzerNote("NO MATCHES")
                state.hits.isEmpty() -> AnalyzerNote("SEARCH FILE CONTENTS UNDER THIS FOLDER")
                else -> GrepResults(state.hits, state.rootPath, onOpenHit)
            }
        }
    }
}

@Composable
private fun GrepTopBar(state: GrepState, onDismiss: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val meta = buildString {
        append("${state.filesScanned} FILES · ${state.hits.size} HITS")
        if (state.truncated) append(" · LIMIT REACHED")
        if (state.running) append(" · SEARCHING")
    }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = "FIND IN FILES · ${state.rootPath.substringAfterLast('/').ifEmpty { state.rootPath }}",
                    style = PaperInkType.label.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                BasicText(meta, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(PaperInkShapes.pill)
                    .background(colors.surfaceRaised)
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                CloseIcon(tint = colors.ink, size = 18.dp)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
    }
}

@Composable
private fun GrepQueryRow(state: GrepState, controller: GrepController) {
    val colors = LocalPaperInkColors.current
    val focus = remember { FocusRequester() }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = state.query,
            onValueChange = controller::setQuery,
            modifier = Modifier.weight(1f).focusRequester(focus),
            textStyle = PaperInkType.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.ink),
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { controller.run() }),
            decorationBox = { inner ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .clip(InputBoxShape)
                        .background(colors.surfaceRaised)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SearchIcon(tint = colors.inkMuted, size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (state.query.isEmpty()) {
                            BasicText("Search file contents", style = PaperInkType.body.copy(color = colors.inkFaint))
                        }
                        inner()
                    }
                    if (state.query.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clickable { controller.setQuery("") }
                                .semantics { contentDescription = "Clear query" },
                            contentAlignment = Alignment.Center,
                        ) {
                            CloseIcon(tint = colors.inkMuted, size = 14.dp)
                        }
                    }
                }
            },
        )
        Spacer(Modifier.width(8.dp))
        val running = state.running
        Box(
            modifier = Modifier
                .heightIn(min = 42.dp)
                .clip(InputBoxShape)
                .background(colors.inverseBg)
                .clickable(role = Role.Button) { if (running) controller.stop() else controller.run() }
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(if (running) "STOP" else "SEARCH", style = PaperInkType.label.copy(color = colors.inverseInk))
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun GrepResults(hits: List<GrepHit>, root: String, onOpenHit: (GrepHit) -> Unit) {
    val colors = LocalPaperInkColors.current
    val mark = SpanStyle(background = colors.inverseBg, color = colors.inverseInk)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        hits.forEachIndexed { i, hit ->
            if (i == 0 || hits[i - 1].path != hit.path) {
                item(key = "h:${hit.path}") {
                    Column {
                        BasicText(
                            text = hit.path.removePrefix(root).trimStart('/').ifEmpty { hit.path.substringAfterLast('/') },
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            style = PaperInkType.bodyStrong.copy(color = colors.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
                    }
                }
            }
            item(key = "l:${hit.path}:${hit.line}") {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clickable { onOpenHit(hit) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = hit.line.toString(),
                            modifier = Modifier.width(48.dp),
                            style = PaperInkType.meta.copy(color = colors.inkMuted),
                        )
                        BasicText(
                            text = highlight(hit, mark),
                            style = PaperInkType.body.copy(color = colors.ink),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(colors.hairline))
                }
            }
        }
    }
}

private fun highlight(hit: GrepHit, mark: SpanStyle): AnnotatedString {
    val s = hit.snippet
    val start = hit.matchStart.coerceIn(0, s.length)
    val end = hit.matchEnd.coerceIn(start, s.length)
    return AnnotatedString.Builder(s).apply { if (end > start) addStyle(mark, start, end) }.toAnnotatedString()
}

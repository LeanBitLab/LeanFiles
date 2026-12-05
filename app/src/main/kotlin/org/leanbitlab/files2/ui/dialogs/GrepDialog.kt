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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.repo.GrepHit
import org.leanbitlab.files2.data.repo.GrepScope
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.screen.FloatingBar
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.state.GrepController
import org.leanbitlab.files2.ui.state.GrepState
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val InputBoxShape = RoundedCornerShape(12.dp)

/** Full-screen content search with bottom-docked controls. [onOpenHit] opens the text viewer at the hit's line. */
@Composable
fun GrepDialog(
    state: GrepState,
    controller: GrepController,
    onOpenHit: (GrepHit) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    BackHandler { if (state.running) controller.stop() else onDismiss() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val error = state.error
            when {
                error != null -> AnalyzerNote(error)
                state.hits.isEmpty() && state.running -> GrepEmptyNote("SEARCHING...")
                state.hits.isEmpty() && state.done -> GrepEmptyNote("NO MATCHES")
                state.hits.isEmpty() -> GrepEmptyNote("SEARCH FILE CONTENTS UNDER THIS FOLDER")
                else -> GrepResults(state.hits, state.rootPath, onOpenHit)
            }
        }
        GrepBottomDock(state = state, controller = controller, onDismiss = onDismiss)
    }
}

@Composable
private fun GrepEmptyNote(text: String) {
    val colors = LocalPaperInkColors.current
    val pal = FileCategoryColors.paletteFor(FileCategory.CODE, colors.isDark)
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(PaperInkShapes.button)
                .background(pal.bg),
            contentAlignment = Alignment.Center,
        ) {
            SearchIcon(tint = pal.text, size = 22.dp)
        }
        Spacer(Modifier.height(14.dp))
        BasicText(text, style = PaperInkType.label.copy(color = colors.inkMuted))
    }
}

@Composable
private fun GrepBottomDock(
    state: GrepState,
    controller: GrepController,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val focus = remember { FocusRequester() }
    val meta = buildString {
        append("${state.filesScanned} FILES · ${state.hits.size} HITS")
        if (state.truncated) append(" · LIMIT REACHED")
        if (state.running) append(" · SEARCHING")
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = "FIND · ${state.rootPath.substringAfterLast('/').ifEmpty { state.rootPath }}",
                style = PaperInkType.label.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            BasicText(meta, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GrepFilterChip("REGEX", on = state.regex, onClick = controller::toggleRegex)
            GrepFilterChip("MATCH CASE", on = state.matchCase, onClick = controller::toggleCase)
            GrepScope.entries.forEach { s -> GrepFilterChip(s.label, on = state.scope == s) { controller.setScope(s) } }
        }
        FloatingBar(horizontalArrangement = Arrangement.Start) {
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
                            .heightIn(min = 40.dp)
                            .clip(InputBoxShape)
                            .background(colors.surfaceRaised)
                            .padding(horizontal = 10.dp),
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
            Spacer(Modifier.width(6.dp))
            val running = state.running
            val btnPal = FileCategoryColors.paletteFor(if (running) FileCategory.VIDEO else FileCategory.CODE, colors.isDark)
            val btnBg = lerp(btnPal.bg, btnPal.border, if (colors.isDark) 0.24f else 0.20f)
            Box(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(InputBoxShape)
                    .background(btnBg)
                    .clickable(role = Role.Button) { if (running) controller.stop() else controller.run() }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(if (running) "STOP" else "GO", style = PaperInkType.label.copy(color = btnPal.text))
            }
            Spacer(Modifier.width(4.dp))
            IconAction(label = "Close finder", contentColor = FileCategoryColors.closeStroke(colors.isDark), onClick = onDismiss) { CloseIcon(tint = it, size = 18.dp) }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun GrepFilterChip(label: String, on: Boolean, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val pal = FileCategoryColors.paletteFor(FileCategory.CODE, colors.isDark)
    val activeBg = lerp(pal.bg, pal.border, if (colors.isDark) 0.28f else 0.22f)
    Box(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(PaperInkShapes.chip)
            .background(if (on) activeBg else colors.surfaceRaised, PaperInkShapes.chip)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = PaperInkType.label.copy(color = if (on) pal.text else colors.inkMuted))
    }
}

@Composable
private fun GrepResults(hits: List<GrepHit>, root: String, onOpenHit: (GrepHit) -> Unit) {
    val colors = LocalPaperInkColors.current
    val markPal = FileCategoryColors.paletteFor(FileCategory.ARCHIVES, colors.isDark)
    val mark = SpanStyle(background = markPal.bg, color = markPal.text)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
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

package org.leanbitlab.files2.ui.dialogs

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.HtmlViewerState
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.state.HtmlViewerController
import org.leanbitlab.files2.ui.theme.CategoryPalette
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun HtmlViewerDialog(
    state: HtmlViewerState,
    controller: HtmlViewerController,
    onViewSource: () -> Unit,
    onOpenExternal: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val docPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val codePal = FileCategoryColors.paletteFor(FileCategory.CODE, colors.isDark)
    val markPal = FileCategoryColors.paletteFor(FileCategory.ARCHIVES, colors.isDark)

    BackHandler {
        when {
            state.selectedHref != null -> controller.dismissLink()
            state.searchActive -> controller.toggleSearch()
            else -> onDismiss()
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(colors.bg)) {
        HtmlHeaderBar(state = state, badgePal = if (state.isDocx) docPal else codePal, colors = colors)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val doc = state.document
            val err = state.error
            when {
                err != null -> AnalyzerNote("CANNOT OPEN DOCUMENT · $err")
                state.loading && doc == null -> AnalyzerNote("PARSING DOCUMENT")
                doc == null || doc.blocks.isEmpty() -> AnalyzerNote("EMPTY DOCUMENT")
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(doc.blocks, key = { idx, _ -> idx }) { _, blk ->
                        HtmlBlockItem(blk, state, docPal, codePal, markPal, colors, controller::selectLink)
                    }
                }
            }
        }
        HtmlBottomBars(state = state, controller = controller, docPal = docPal)
        HtmlDockBar(state = state, controller = controller, codePal = codePal, docPal = docPal, onViewSource = onViewSource, onOpenExternal = onOpenExternal, onDismiss = onDismiss)
    }
}

@Composable
private fun HtmlHeaderBar(state: HtmlViewerState, badgePal: CategoryPalette, colors: PaperInkColors) {
    val doc = state.document
    val title = doc?.title?.ifBlank { state.name } ?: state.name
    val meta = buildString {
        append(state.name)
        if (doc != null) append(" · ${doc.blocks.size} BLOCKS")
        if (doc?.truncated == true) append(" · TRUNCATED")
    }
    Column(modifier = Modifier.fillMaxWidth().background(colors.surface)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                BasicText(title, style = PaperInkType.bodyStrong.copy(color = colors.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                BasicText(meta, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                modifier = Modifier.clip(PaperInkShapes.chip).background(badgePal.bg).padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                BasicText(if (state.isDocx) "DOCX" else "HTML", style = PaperInkType.label.copy(color = badgePal.text))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
    }
}

@Composable
private fun HtmlBottomBars(
    state: HtmlViewerState,
    controller: HtmlViewerController,
    docPal: CategoryPalette,
) {
    val colors = LocalPaperInkColors.current
    val clipboard = LocalClipboardManager.current
    val matchCount = remember(state.document, state.searchQuery) {
        val q = state.searchQuery
        if (q.isBlank()) 0 else state.document?.blocks?.sumOf { countHits(it.text, q) } ?: 0
    }
    state.selectedHref?.let { href ->
        Row(
            modifier = Modifier.fillMaxWidth().background(colors.surface).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("LINK: $href", style = PaperInkType.meta.copy(color = docPal.text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
            DockPill("COPY", colors.surfaceRaised, colors.ink) { clipboard.setText(AnnotatedString(href)); controller.dismissLink() }
            Spacer(Modifier.width(6.dp))
            DockPill("OK", docPal.bg, docPal.text, controller::dismissLink)
        }
    }
    if (state.searchActive) {
        Row(
            modifier = Modifier.fillMaxWidth().imePadding().padding(horizontal = 12.dp, vertical = 4.dp).clip(PaperInkShapes.bar).background(colors.surface).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (state.searchQuery.isEmpty()) BasicText("Find in page...", style = PaperInkType.body.copy(color = colors.inkFaint))
                BasicTextField(
                    value = state.searchQuery,
                    onValueChange = controller::updateSearchQuery,
                    singleLine = true,
                    textStyle = PaperInkType.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.ink),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (state.searchQuery.isNotBlank()) BasicText("$matchCount", style = PaperInkType.meta.copy(color = colors.inkMuted), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

private val DockShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)

@Composable
private fun HtmlDockBar(
    state: HtmlViewerState,
    controller: HtmlViewerController,
    codePal: CategoryPalette,
    docPal: CategoryPalette,
    onViewSource: () -> Unit,
    onOpenExternal: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface, DockShape)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val pct = (state.textScale * 100).toInt()
            DockPill("A-", colors.surfaceRaised, colors.ink) { controller.stepTextScale(-0.15f) }
            BasicText("$pct%", style = PaperInkType.meta.copy(color = colors.inkMuted))
            DockPill("A+", colors.surfaceRaised, colors.ink) { controller.stepTextScale(0.15f) }
            val searchBg = if (state.searchActive) lerp(docPal.bg, docPal.border, if (colors.isDark) 0.28f else 0.22f) else colors.surfaceRaised
            Box(
                modifier = Modifier.heightIn(min = 36.dp).clip(PaperInkShapes.button).background(searchBg).clickable(role = Role.Button, onClick = controller::toggleSearch).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) { SearchIcon(tint = if (state.searchActive) docPal.text else colors.ink, size = 16.dp) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (state.isDocx) {
                DockPill("OPEN", docPal.bg, docPal.text, onOpenExternal)
            } else {
                DockPill("SOURCE", codePal.bg, codePal.text, onViewSource)
            }
            IconAction(label = "Close HTML viewer", onClick = onDismiss) { CloseIcon(tint = it, size = 18.dp) }
        }
    }
}

@Composable
private fun DockPill(label: String, bg: Color, ink: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier.heightIn(min = 36.dp).clip(PaperInkShapes.button).background(bg).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = PaperInkType.label.copy(color = ink))
    }
}

private fun countHits(hay: String, needle: String): Int {
    val lHay = hay.lowercase()
    val lNeedle = needle.lowercase()
    var count = 0
    var pos = 0
    while (pos < lHay.length) {
        val i = lHay.indexOf(lNeedle, pos)
        if (i < 0) break
        count++
        pos = i + lNeedle.length
    }
    return count
}

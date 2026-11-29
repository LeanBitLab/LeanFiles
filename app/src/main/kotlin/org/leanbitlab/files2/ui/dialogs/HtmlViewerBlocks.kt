package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.leanbitlab.files2.data.model.HtmlBlock
import org.leanbitlab.files2.data.model.HtmlBlockKind
import org.leanbitlab.files2.data.model.HtmlViewerState
import org.leanbitlab.files2.ui.theme.CategoryPalette
import org.leanbitlab.files2.ui.theme.PaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val CodeBlockShape = RoundedCornerShape(12.dp)

@Composable
internal fun HtmlBlockItem(
    block: HtmlBlock,
    state: HtmlViewerState,
    docPal: CategoryPalette,
    codePal: CategoryPalette,
    markPal: CategoryPalette,
    colors: PaperInkColors,
    onLinkClick: (String) -> Unit,
) {
    if (block.kind == HtmlBlockKind.RULE) {
        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(colors.hairline))
        return
    }
    if (block.kind == HtmlBlockKind.PRE) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CodeBlockShape)
                .background(colors.surface)
                .border(1.dp, colors.hairline, CodeBlockShape)
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            BasicText(
                text = block.text,
                style = PaperInkType.meta.copy(color = colors.ink, fontSize = (13f * state.textScale).sp, lineHeight = (19f * state.textScale).sp),
            )
        }
        return
    }
    val annotated = remember(block, state.searchQuery, colors.isDark) {
        buildBlockText(block, state.searchQuery, docPal, codePal, markPal, onLinkClick)
    }
    val baseStyle = when (block.kind) {
        HtmlBlockKind.H1 -> PaperInkType.title.copy(color = colors.ink, fontSize = (22f * state.textScale).sp, lineHeight = (28f * state.textScale).sp, fontWeight = FontWeight.SemiBold)
        HtmlBlockKind.H2 -> PaperInkType.title.copy(color = colors.ink, fontSize = (18f * state.textScale).sp, lineHeight = (24f * state.textScale).sp)
        HtmlBlockKind.H3 -> PaperInkType.bodyStrong.copy(color = colors.ink, fontSize = (16f * state.textScale).sp, lineHeight = (22f * state.textScale).sp)
        else -> PaperInkType.body.copy(color = colors.ink, fontSize = (15f * state.textScale).sp, lineHeight = (22f * state.textScale).sp)
    }
    when (block.kind) {
        HtmlBlockKind.LIST_ITEM -> Row(modifier = Modifier.fillMaxWidth().padding(start = 6.dp)) {
            BasicText("•", style = baseStyle.copy(color = colors.inkMuted), modifier = Modifier.padding(end = 10.dp))
            BasicText(annotated, style = baseStyle, modifier = Modifier.weight(1f))
        }
        HtmlBlockKind.QUOTE -> Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(PaperInkShapes.chip).background(colors.surface),
        ) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(docPal.border))
            BasicText(annotated, style = baseStyle.copy(color = colors.inkMuted), modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
        }
        else -> BasicText(annotated, style = baseStyle, modifier = Modifier.fillMaxWidth())
    }
}

private fun buildBlockText(
    block: HtmlBlock,
    query: String,
    docPal: CategoryPalette,
    codePal: CategoryPalette,
    markPal: CategoryPalette,
    onLinkClick: (String) -> Unit,
): AnnotatedString = buildAnnotatedString {
    append(block.text)
    block.spans.forEach { sp ->
        val start = sp.start.coerceIn(0, block.text.length)
        val end = sp.end.coerceIn(start, block.text.length)
        if (end <= start) return@forEach
        if (sp.bold) addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, end)
        if (sp.italic) addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, end)
        if (sp.code) addStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codePal.bg, color = codePal.text), start, end)
        sp.linkHref?.let { href ->
            val linkStyle = SpanStyle(color = docPal.text, textDecoration = TextDecoration.Underline)
            addLink(LinkAnnotation.Clickable(href, TextLinkStyles(style = linkStyle)) { onLinkClick(href) }, start, end)
        }
    }
    if (query.isNotBlank()) {
        val q = query.lowercase()
        val hay = block.text.lowercase()
        var pos = 0
        while (pos < hay.length) {
            val found = hay.indexOf(q, pos)
            if (found < 0) break
            addStyle(SpanStyle(background = markPal.bg, color = markPal.text), found, found + q.length)
            pos = found + q.length
        }
    }
}

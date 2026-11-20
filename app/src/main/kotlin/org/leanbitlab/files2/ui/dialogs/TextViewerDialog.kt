package org.leanbitlab.files2.ui.dialogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.leanbitlab.files2.data.model.TextViewerState
import org.leanbitlab.files2.data.repo.TextPager
import org.leanbitlab.files2.ui.state.TextViewerController
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TextViewerDialog(
    state: TextViewerState,
    controller: TextViewerController,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    BackHandler(onBack = onDismiss)
    val listState = rememberLazyListState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding(),
    ) {
        TextViewerTopBar(state = state, onToggleHex = controller::toggleHex, onDismiss = onDismiss)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val error = state.error
            when {
                error != null -> CenteredNote("Cannot open file: $error")
                state.loading && state.lines.isEmpty() && state.hexBytes == null -> CenteredNote("Loading")
                state.hexMode -> HexContent(state, listState)
                else -> TextContent(state, listState)
            }
        }
        if (state.isPaged) {
            TextViewerBottomBar(state = state, onPrev = controller::previousPage, onNext = controller::nextPage)
        }
    }
}

@Composable
private fun CenteredNote(text: String) {
    val colors = LocalPaperInkColors.current
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        BasicText(text = text, style = PaperInkType.body.copy(color = colors.inkMuted))
    }
}

/** Scrolls to the top of a new page, or to its end when it was reached with Prev. */
@Composable
private fun PageScrollEffect(state: TextViewerState, listState: LazyListState, itemCount: Int) {
    LaunchedEffect(state.pageOffset, state.hexMode, state.loading, itemCount) {
        if (!state.loading) listState.scrollToItem(if (state.anchorEnd) maxOf(itemCount - 1, 0) else 0)
    }
}

@Composable
private fun TextContent(state: TextViewerState, listState: LazyListState) {
    val colors = LocalPaperInkColors.current
    val digits = state.nextFirstLine.toString().length
    val blank = " ".repeat(digits)
    val lines = state.lines
    PageScrollEffect(state, listState, lines.size)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        items(count = lines.size) { i ->
            val line = lines[i]
            Row(modifier = Modifier.fillMaxWidth()) {
                BasicText(
                    text = line.number?.toString()?.padStart(digits) ?: blank,
                    style = PaperInkType.meta.copy(color = colors.inkFaint),
                )
                Spacer(modifier = Modifier.width(10.dp))
                BasicText(
                    text = line.text,
                    style = PaperInkType.meta.copy(color = colors.ink),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HexContent(state: TextViewerState, listState: LazyListState) {
    val colors = LocalPaperInkColors.current
    val page = state.hexBytes ?: return
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val bytesPerRow = if (maxWidth >= 600.dp) 16 else 8
        val rows = TextPager.hexRowCount(page.length, bytesPerRow)
        val style = PaperInkType.meta.copy(color = colors.ink, fontSize = 12.sp, lineHeight = 17.sp)
        PageScrollEffect(state, listState, rows)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            items(count = rows) { row ->
                BasicText(
                    text = TextPager.hexRow(page.bytes, page.length, row, bytesPerRow, state.pageOffset),
                    style = style,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}
